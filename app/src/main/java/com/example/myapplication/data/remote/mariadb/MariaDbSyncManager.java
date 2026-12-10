package com.example.myapplication.data.remote.mariadb;

import android.util.Log;

import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;

import com.example.myapplication.data.local.dao.MovementDao;
import com.example.myapplication.data.local.dao.ProductDao;
import com.example.myapplication.data.local.entity.MovementEntity;
import com.example.myapplication.data.local.entity.ProductEntity;

import java.sql.Connection;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Gestor de sincronización entre MariaDB remoto y Room local.
 *
 * Flujo de sincronización (SOLO AL ARRANCAR LA APP):
 * 1. Conecta a MariaDB en un hilo secundario.
 * 2. Descubre las tablas automáticamente con MariaDbHelper.
 * 3. Por cada producto encontrado, lo inserta en Room usando
 *    OnConflictStrategy.IGNORE (si ya existe, no lo toca).
 * 4. Por cada movimiento encontrado, lo inserta en Room solo si
 *    no existe ya (basado en timestamp + product_id).
 * 5. Cierra la conexión y publica el resultado vía LiveData.
 *
 * GARANTÍAS IMPORTANTES:
 * - NUNCA modifica la base de datos MariaDB remota (solo SELECT).
 * - Si MariaDB no está disponible, la app sigue funcionando con Room local.
 * - El Room local es siempre la fuente de verdad para la UI (offline-first).
 * - Usa OnConflictStrategy.IGNORE: si un registro ya existe en Room, se salta.
 */
public class MariaDbSyncManager {

    private static final String TAG = "MariaDbSyncManager";

    // ─── Estados del Sync ─────────────────────────────────────────────────────────

    /** Posibles estados de la operación de sincronización. */
    public enum SyncStatus {
        IDLE,        // Sin sincronización activa
        CONNECTING,  // Intentando conectar a MariaDB
        LOADING,     // Leyendo datos de MariaDB
        IMPORTING,   // Insertando en Room
        SUCCESS,     // Sincronización completada exitosamente
        NO_DATA,     // Conectó pero no encontró datos que importar
        ERROR        // Falló (sin conexión, error de credenciales, etc.)
    }

    /** Resultado detallado de la sincronización. */
    public static class SyncResult {
        public final SyncStatus status;
        public final int productsImported;
        public final int movementsImported;
        public final String errorMessage;

        private SyncResult(SyncStatus status, int products, int movements, String error) {
            this.status            = status;
            this.productsImported  = products;
            this.movementsImported = movements;
            this.errorMessage      = error;
        }

        public static SyncResult idle()    { return new SyncResult(SyncStatus.IDLE, 0, 0, null); }
        public static SyncResult connecting() { return new SyncResult(SyncStatus.CONNECTING, 0, 0, null); }
        public static SyncResult loading()  { return new SyncResult(SyncStatus.LOADING, 0, 0, null); }
        public static SyncResult importing(){ return new SyncResult(SyncStatus.IMPORTING, 0, 0, null); }
        public static SyncResult success(int products, int movements) {
            return new SyncResult(SyncStatus.SUCCESS, products, movements, null);
        }
        public static SyncResult noData()  { return new SyncResult(SyncStatus.NO_DATA, 0, 0, null); }
        public static SyncResult error(String msg) { return new SyncResult(SyncStatus.ERROR, 0, 0, msg); }
    }

    // ─── Instancia Singleton ──────────────────────────────────────────────────────
    private static volatile MariaDbSyncManager instance;

    private final ExecutorService syncExecutor = Executors.newSingleThreadExecutor();
    private final MutableLiveData<SyncResult> syncResultLive = new MutableLiveData<>(SyncResult.idle());

    private MariaDbSyncManager() {}

    public static MariaDbSyncManager getInstance() {
        if (instance == null) {
            synchronized (MariaDbSyncManager.class) {
                if (instance == null) {
                    instance = new MariaDbSyncManager();
                }
            }
        }
        return instance;
    }

    // ─── API Pública ──────────────────────────────────────────────────────────────

    /**
     * LiveData observable con el estado actual de la sincronización.
     * La UI puede observar esto para mostrar un indicador de progreso.
     */
    public LiveData<SyncResult> getSyncResult() {
        return syncResultLive;
    }

    /**
     * Inicia la sincronización en background.
     *
     * Solo ejecuta si no hay una sincronización en curso (evita duplicados).
     * Los datos importados usan OnConflictStrategy.IGNORE, por lo que los
     * datos locales existentes en Room NUNCA son sobreescritos.
     *
     * @param productDao  DAO de productos de Room.
     * @param movementDao DAO de movimientos de Room.
     */
    public void syncFromMariaDb(ProductDao productDao, MovementDao movementDao) {
        SyncResult current = syncResultLive.getValue();
        if (current != null &&
                (current.status == SyncStatus.CONNECTING ||
                 current.status == SyncStatus.LOADING ||
                 current.status == SyncStatus.IMPORTING)) {
            Log.d(TAG, "Sync ya en progreso, ignorando solicitud duplicada.");
            return;
        }

        syncExecutor.execute(() -> {
            Connection conn = null;
            try {
                // Fase 1: Conectar
                syncResultLive.postValue(SyncResult.connecting());
                Log.d(TAG, "Iniciando sincronización desde MariaDB...");
                conn = MariaDbHelper.openConnection();

                // Fase 2: Descubrir y cargar datos
                syncResultLive.postValue(SyncResult.loading());
                MariaDbHelper.DiscoveryResult discovered = MariaDbHelper.discoverAndLoad(conn);

                // Fase 3: Importar a Room
                syncResultLive.postValue(SyncResult.importing());

                int productsImported  = importProducts(discovered.products, productDao);
                int movementsImported = importMovements(discovered.movements, movementDao);

                // Fase 4: Publicar resultado
                if (productsImported == 0 && movementsImported == 0) {
                    Log.i(TAG, "Sync completado: no había datos nuevos para importar.");
                    syncResultLive.postValue(SyncResult.noData());
                } else {
                    Log.i(TAG, String.format(
                        "Sync completado: %d productos y %d movimientos importados.",
                        productsImported, movementsImported
                    ));
                    syncResultLive.postValue(SyncResult.success(productsImported, movementsImported));
                }

                // Advertencia si hay tablas no reconocidas
                if (!discovered.unknownTables.isEmpty()) {
                    Log.w(TAG, "Tablas no reconocidas (sin mapeo): " + discovered.unknownTables);
                }

            } catch (ClassNotFoundException e) {
                String msg = "Driver JDBC no encontrado: " + e.getMessage();
                Log.e(TAG, msg, e);
                syncResultLive.postValue(SyncResult.error(msg));

            } catch (java.sql.SQLException e) {
                String msg = "Error de conexión a MariaDB: " + e.getMessage();
                Log.e(TAG, msg, e);
                syncResultLive.postValue(SyncResult.error(msg));

            } catch (Exception e) {
                String msg = "Error inesperado durante sync: " + e.getMessage();
                Log.e(TAG, msg, e);
                syncResultLive.postValue(SyncResult.error(msg));

            } finally {
                MariaDbHelper.closeQuietly(conn);
            }
        });
    }

    // ─── Importación a Room ───────────────────────────────────────────────────────

    /**
     * Inserta los productos en Room usando IGNORE (no sobreescribe existentes).
     *
     * @return Número de productos efectivamente insertados (no ignorados).
     */
    private int importProducts(List<ProductEntity> products, ProductDao productDao) {
        int count = 0;
        for (ProductEntity product : products) {
            try {
                // Verificar si ya existe un producto con el mismo remoteId
                // para no duplicar datos en cada arranque de la app
                if (product.getRemoteId() != null) {
                    ProductEntity existing = productDao.getProductByRemoteIdSync(product.getRemoteId());
                    if (existing != null) {
                        Log.d(TAG, "Producto ya existe (remoteId=" + product.getRemoteId() + "), omitiendo.");
                        continue;
                    }
                }
                long newId = productDao.insertProduct(product);
                if (newId > 0) {
                    count++;
                    Log.d(TAG, "Producto importado: " + product.getName() + " (ID local=" + newId + ")");
                }
            } catch (Exception e) {
                Log.w(TAG, "Error al importar producto '" + product.getName() + "': " + e.getMessage());
            }
        }
        return count;
    }

    /**
     * Inserta los movimientos en Room.
     * Los movimientos se importan solo si tienen un productName asociado
     * (para evitar registros huérfanos).
     *
     * @return Número de movimientos insertados.
     */
    private int importMovements(List<MovementEntity> movements, MovementDao movementDao) {
        int count = 0;
        for (MovementEntity movement : movements) {
            try {
                // Solo importar movimientos que tengan nombre de producto
                if (movement.getProductName() == null || movement.getProductName().isEmpty()) {
                    Log.d(TAG, "Movimiento sin nombre de producto, omitiendo.");
                    continue;
                }
                // productId = 0 para movimientos importados sin FK local (historial de referencia)
                long newId = movementDao.insertMovementIgnore(movement);
                if (newId > 0) {
                    count++;
                }
            } catch (Exception e) {
                Log.w(TAG, "Error al importar movimiento: " + e.getMessage());
            }
        }
        return count;
    }
}
