package com.example.myapplication.data.remote.mariadb;

import android.util.Log;

import com.example.myapplication.data.local.entity.MovementEntity;
import com.example.myapplication.data.local.entity.ProductEntity;

import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Helper para conexiones JDBC directas a MariaDB.
 *
 * Responsabilidades:
 * 1. Abrir y cerrar conexiones JDBC de forma segura.
 * 2. Descubrir dinámicamente las tablas de la base de datos.
 * 3. Intentar mapear las tablas encontradas a los modelos locales
 *    (ProductEntity / MovementEntity) en base a los nombres de columnas.
 * 4. Proporcionar acceso de SOLO LECTURA — nunca modifica la BD remota.
 *
 * IMPORTANTE: Todos los métodos de este helper deben llamarse desde
 * hilos secundarios (ExecutorService, AsyncTask, etc.), NUNCA desde
 * el hilo principal de Android (causaría NetworkOnMainThreadException).
 */
public class MariaDbHelper {

    private static final String TAG = "MariaDbHelper";

    // ─── Resultado del Descubrimiento ─────────────────────────────────────────────

    /**
     * Resultado de la operación de descubrimiento de tablas.
     * Contiene las listas mapeadas listas para insertar en Room.
     */
    public static class DiscoveryResult {
        /** Productos encontrados y mapeados desde la BD remota. */
        public final List<ProductEntity>  products;
        /** Movimientos encontrados y mapeados desde la BD remota. */
        public final List<MovementEntity> movements;
        /** Tablas encontradas que NO pudieron mapearse a ningún modelo. */
        public final List<String>         unknownTables;

        public DiscoveryResult(
                List<ProductEntity> products,
                List<MovementEntity> movements,
                List<String> unknownTables
        ) {
            this.products      = products;
            this.movements     = movements;
            this.unknownTables = unknownTables;
        }
    }

    // ─── Conexión ────────────────────────────────────────────────────────────────

    /**
     * Abre una conexión JDBC a MariaDB.
     * Debe cerrarse siempre en un bloque finally.
     *
     * @return Conexión activa.
     * @throws SQLException Si no puede conectar (host inalcanzable, credenciales, etc.)
     * @throws ClassNotFoundException Si el driver JDBC no está en el classpath.
     */
    public static Connection openConnection() throws SQLException, ClassNotFoundException {
        Class.forName("org.mariadb.jdbc.Driver");
        Log.d(TAG, "Conectando a MariaDB: " + MariaDbConfig.HOST + ":" + MariaDbConfig.PORT);
        Connection conn = DriverManager.getConnection(
                MariaDbConfig.buildJdbcUrl(),
                MariaDbConfig.USERNAME,
                MariaDbConfig.PASSWORD
        );
        Log.d(TAG, "Conexión establecida correctamente.");
        return conn;
    }

    /**
     * Cierra una conexión JDBC de forma segura (ignora errores al cerrar).
     *
     * @param conn Conexión a cerrar (puede ser null).
     */
    public static void closeQuietly(Connection conn) {
        if (conn != null) {
            try {
                conn.close();
                Log.d(TAG, "Conexión cerrada.");
            } catch (SQLException e) {
                Log.w(TAG, "Error al cerrar conexión (ignorado): " + e.getMessage());
            }
        }
    }

    // ─── Descubrimiento Automático ────────────────────────────────────────────────

    /**
     * Descubre todas las tablas de la base de datos y las mapea automáticamente
     * a los modelos locales según los nombres de sus columnas.
     *
     * Estrategia de mapeo:
     * - Si una tabla tiene columnas similares a ProductEntity → se mapea como productos.
     * - Si una tabla tiene columnas similares a MovementEntity → se mapea como movimientos.
     * - Si no coincide con ningún modelo, se registra en 'unknownTables'.
     *
     * @param conn Conexión JDBC abierta.
     * @return DiscoveryResult con todas las listas mapeadas.
     * @throws SQLException Si ocurre un error al leer los metadatos o datos.
     */
    public static DiscoveryResult discoverAndLoad(Connection conn) throws SQLException {
        List<ProductEntity>  allProducts  = new ArrayList<>();
        List<MovementEntity> allMovements = new ArrayList<>();
        List<String>         unknownTables = new ArrayList<>();

        // 1. Obtener lista de tablas del schema
        DatabaseMetaData meta = conn.getMetaData();
        ResultSet tables = meta.getTables(MariaDbConfig.DATABASE, null, "%", new String[]{"TABLE"});

        List<String> tableNames = new ArrayList<>();
        while (tables.next()) {
            tableNames.add(tables.getString("TABLE_NAME"));
        }
        tables.close();

        Log.d(TAG, "Tablas encontradas en '" + MariaDbConfig.DATABASE + "': " + tableNames);

        // 2. Para cada tabla, obtener columnas y decidir cómo mapear
        for (String tableName : tableNames) {
            try {
                Set<String> columns = getColumnNames(conn, tableName);
                Log.d(TAG, "Tabla '" + tableName + "' — columnas: " + columns);

                if (looksLikeProducts(columns)) {
                    Log.d(TAG, "  → Mapeando como PRODUCTOS");
                    List<ProductEntity> products = loadProducts(conn, tableName, columns);
                    allProducts.addAll(products);
                    Log.d(TAG, "  → " + products.size() + " productos cargados de '" + tableName + "'");

                } else if (looksLikeMovements(columns)) {
                    Log.d(TAG, "  → Mapeando como MOVIMIENTOS");
                    List<MovementEntity> movements = loadMovements(conn, tableName, columns);
                    allMovements.addAll(movements);
                    Log.d(TAG, "  → " + movements.size() + " movimientos cargados de '" + tableName + "'");

                } else {
                    Log.w(TAG, "  → Tabla '" + tableName + "' no coincide con ningún modelo conocido.");
                    unknownTables.add(tableName);
                }
            } catch (SQLException e) {
                Log.e(TAG, "Error al procesar tabla '" + tableName + "': " + e.getMessage());
                // Continuar con las demás tablas aunque falle una
            }
        }

        return new DiscoveryResult(allProducts, allMovements, unknownTables);
    }

    // ─── Helpers: Detección de Esquema ────────────────────────────────────────────

    /**
     * Obtiene los nombres de columnas de una tabla (en minúsculas para comparación).
     */
    private static Set<String> getColumnNames(Connection conn, String tableName) throws SQLException {
        Set<String> columns = new HashSet<>();
        try (Statement stmt = conn.createStatement();
             ResultSet rs = stmt.executeQuery("SELECT * FROM `" + tableName + "` LIMIT 0")) {
            ResultSetMetaData rsMeta = rs.getMetaData();
            for (int i = 1; i <= rsMeta.getColumnCount(); i++) {
                columns.add(rsMeta.getColumnName(i).toLowerCase());
            }
        }
        return columns;
    }

    /**
     * Determina si una tabla parece contener Productos.
     * Busca columnas características: nombre/name y stock.
     */
    private static boolean looksLikeProducts(Set<String> columns) {
        // Debe tener alguna columna de nombre y alguna de stock
        boolean hasName  = hasAny(columns, "name", "nombre", "producto", "product_name", "descripcion", "description");
        boolean hasStock = hasAny(columns, "stock", "cantidad", "quantity", "inventory", "inventario");
        return hasName && hasStock;
    }

    /**
     * Determina si una tabla parece contener Movimientos/Historial.
     * Busca columnas características: tipo de movimiento y cantidad.
     */
    private static boolean looksLikeMovements(Set<String> columns) {
        boolean hasType = hasAny(columns, "movement_type", "tipo", "type", "movimiento", "tipo_movimiento");
        boolean hasQty  = hasAny(columns, "quantity", "cantidad", "qty", "amount");
        return hasType && hasQty;
    }

    /** Devuelve true si el set contiene al menos uno de los términos dados. */
    private static boolean hasAny(Set<String> columns, String... terms) {
        for (String term : terms) {
            if (columns.contains(term)) return true;
            // Búsqueda parcial: si alguna columna contiene el término
            for (String col : columns) {
                if (col.contains(term)) return true;
            }
        }
        return false;
    }

    // ─── Helpers: Carga de Datos ──────────────────────────────────────────────────

    /**
     * Lee todas las filas de una tabla de productos y las mapea a ProductEntity.
     * Es flexible: intenta varias variantes de nombre de columna.
     */
    private static List<ProductEntity> loadProducts(
            Connection conn, String tableName, Set<String> cols
    ) throws SQLException {
        List<ProductEntity> list = new ArrayList<>();

        try (Statement stmt = conn.createStatement();
             ResultSet rs = stmt.executeQuery("SELECT * FROM `" + tableName + "`")) {

            ResultSetMetaData meta = rs.getMetaData();
            // Mapa real de columnas con su índice (para acceso rápido)
            java.util.Map<String, Integer> colIndex = buildColIndex(meta);

            while (rs.next()) {
                ProductEntity p = new ProductEntity();

                // ID remoto — guardamos el ID de la BD remota en remoteId
                Integer idIdx = findCol(colIndex, "id", "product_id", "id_producto");
                if (idIdx != null) {
                    p.setRemoteId(String.valueOf(rs.getInt(idIdx)));
                }

                // Nombre
                Integer nameIdx = findCol(colIndex, "name", "nombre", "product_name", "descripcion", "description", "producto");
                if (nameIdx != null) {
                    p.setName(rs.getString(nameIdx));
                }

                // Categoría
                Integer catIdx = findCol(colIndex, "category", "categoria", "cat", "tipo");
                if (catIdx != null) {
                    p.setCategory(rs.getString(catIdx));
                }

                // Ubicación
                Integer locIdx = findCol(colIndex, "location", "ubicacion", "lugar", "almacen");
                if (locIdx != null) {
                    p.setLocation(rs.getString(locIdx));
                }

                // Precio
                Integer priceIdx = findCol(colIndex, "price", "precio", "valor", "cost", "costo");
                if (priceIdx != null) {
                    try { p.setPrice(rs.getDouble(priceIdx)); } catch (Exception ignored) {}
                }

                // Stock
                Integer stockIdx = findCol(colIndex, "stock", "cantidad", "quantity", "inventory", "inventario");
                if (stockIdx != null) {
                    try { p.setStock(rs.getInt(stockIdx)); } catch (Exception ignored) {}
                }

                // Código de barras
                Integer barcodeIdx = findCol(colIndex, "barcode", "codigo_barras", "ean", "codigo", "upc");
                if (barcodeIdx != null) {
                    p.setBarcode(rs.getString(barcodeIdx));
                }

                // URL de imagen
                Integer imgIdx = findCol(colIndex, "image_url", "imagen", "image", "foto", "photo");
                if (imgIdx != null) {
                    p.setImageUrl(rs.getString(imgIdx));
                }

                // Solo agregar si tiene nombre (mínimo requerido)
                if (p.getName() != null && !p.getName().isEmpty()) {
                    list.add(p);
                }
            }
        }
        return list;
    }

    /**
     * Lee todas las filas de una tabla de movimientos y las mapea a MovementEntity.
     */
    private static List<MovementEntity> loadMovements(
            Connection conn, String tableName, Set<String> cols
    ) throws SQLException {
        List<MovementEntity> list = new ArrayList<>();

        try (Statement stmt = conn.createStatement();
             ResultSet rs = stmt.executeQuery("SELECT * FROM `" + tableName + "`")) {

            ResultSetMetaData meta = rs.getMetaData();
            java.util.Map<String, Integer> colIndex = buildColIndex(meta);

            while (rs.next()) {
                MovementEntity m = new MovementEntity();

                // Tipo de movimiento
                Integer typeIdx = findCol(colIndex, "movement_type", "tipo", "type", "movimiento", "tipo_movimiento");
                if (typeIdx != null) {
                    String raw = rs.getString(typeIdx);
                    m.setMovementType(normalizeMovementType(raw));
                }

                // Cantidad
                Integer qtyIdx = findCol(colIndex, "quantity", "cantidad", "qty", "amount");
                if (qtyIdx != null) {
                    try { m.setQuantity(rs.getInt(qtyIdx)); } catch (Exception ignored) {}
                }

                // Nombre del producto
                Integer pNameIdx = findCol(colIndex, "product_name", "nombre_producto", "producto", "name");
                if (pNameIdx != null) {
                    m.setProductName(rs.getString(pNameIdx));
                }

                // Stock antes
                Integer sbIdx = findCol(colIndex, "stock_before", "stock_anterior", "antes");
                if (sbIdx != null) {
                    try { m.setStockBefore(rs.getInt(sbIdx)); } catch (Exception ignored) {}
                }

                // Stock después
                Integer saIdx = findCol(colIndex, "stock_after", "stock_posterior", "despues");
                if (saIdx != null) {
                    try { m.setStockAfter(rs.getInt(saIdx)); } catch (Exception ignored) {}
                }

                // Usuario
                Integer userIdx = findCol(colIndex, "user", "usuario", "operador");
                if (userIdx != null) {
                    m.setUser(rs.getString(userIdx));
                }

                // Notas
                Integer notesIdx = findCol(colIndex, "notes", "notas", "observacion", "descripcion");
                if (notesIdx != null) {
                    m.setNotes(rs.getString(notesIdx));
                }

                // Timestamp
                Integer tsIdx = findCol(colIndex, "timestamp", "fecha", "created_at", "date", "fecha_movimiento");
                if (tsIdx != null) {
                    try {
                        java.sql.Timestamp ts = rs.getTimestamp(tsIdx);
                        if (ts != null) m.setTimestamp(ts.getTime());
                    } catch (Exception ignored) {}
                }

                list.add(m);
            }
        }
        return list;
    }

    // ─── Utilidades Privadas ──────────────────────────────────────────────────────

    /**
     * Construye un mapa nombre_columna_lowercase → índice_jdbc (1-based).
     */
    private static java.util.Map<String, Integer> buildColIndex(ResultSetMetaData meta) throws SQLException {
        java.util.Map<String, Integer> map = new java.util.LinkedHashMap<>();
        for (int i = 1; i <= meta.getColumnCount(); i++) {
            map.put(meta.getColumnName(i).toLowerCase(), i);
        }
        return map;
    }

    /**
     * Busca el primer índice de columna que coincida con alguna de las variantes dadas.
     * También hace búsqueda parcial (si el nombre de columna contiene el término).
     *
     * @return Índice JDBC (1-based) o null si no se encontró ninguna variante.
     */
    private static Integer findCol(java.util.Map<String, Integer> colIndex, String... variants) {
        // Primero búsqueda exacta
        for (String v : variants) {
            if (colIndex.containsKey(v)) return colIndex.get(v);
        }
        // Luego búsqueda parcial
        for (String v : variants) {
            for (java.util.Map.Entry<String, Integer> e : colIndex.entrySet()) {
                if (e.getKey().contains(v)) return e.getValue();
            }
        }
        return null;
    }

    /**
     * Normaliza el tipo de movimiento de la BD remota a los tipos estándar
     * usados por MovementEntity (ENTRADA, SALIDA, MERMA).
     */
    private static String normalizeMovementType(String raw) {
        if (raw == null) return MovementEntity.TYPE_ENTRADA;
        String upper = raw.trim().toUpperCase();
        if (upper.contains("ENTR") || upper.contains("IN") || upper.contains("COMPRA")) {
            return MovementEntity.TYPE_ENTRADA;
        } else if (upper.contains("MERM") || upper.contains("PERD") || upper.contains("DANO")) {
            return MovementEntity.TYPE_MERMA;
        } else {
            return MovementEntity.TYPE_SALIDA; // default para SALIDA/OUT/VENTA
        }
    }
}
