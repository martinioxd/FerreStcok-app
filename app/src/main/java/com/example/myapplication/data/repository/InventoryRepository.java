package com.example.myapplication.data.repository;

import android.content.Context;
import android.util.Log;

import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;

import com.example.myapplication.data.local.AppDatabase;
import com.example.myapplication.data.local.dao.MovementDao;
import com.example.myapplication.data.local.dao.ProductDao;
import com.example.myapplication.data.local.entity.MovementEntity;
import com.example.myapplication.data.local.entity.ProductEntity;
import com.example.myapplication.data.payment.PaymentEvent;
import com.example.myapplication.data.payment.PaymentEventProcessor;
import com.example.myapplication.data.remote.model.OpenFoodFactsResponse;
import com.example.myapplication.util.Resource;
import com.google.firebase.database.DataSnapshot;
import com.google.firebase.database.DatabaseReference;
import com.google.firebase.database.FirebaseDatabase;
import com.google.firebase.database.DatabaseError;
import com.google.firebase.database.ValueEventListener;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Repository 100% Offline-First para el inventario de FerreStock.
 * <p>
 * Características:
 * - Persistencia local con Room (base SQLite local).
 * - Firebase Realtime Database con persistence activada (modo offline).
 * - Sincronización opcional solo para respaldo, nunca operación crítica.
 * - Sin dependencia de servidores externos de pagos.
 * - Todos los cálculos de stock se hacen localmente y después se
 *   propagan a Firebase de forma atómica.
 * </p>
 */
public class InventoryRepository {

    private static final String TAG = "InventoryRepository";

    private static volatile InventoryRepository instance;

    private final AppDatabase database;
    private final ProductDao productDao;
    private final MovementDao movementDao;
    private final DatabaseReference usersRootRef;
    private DatabaseReference userProductsRef;
    private DatabaseReference userMovementsRef;
    private int currentUserId;
    private String currentFirebaseUid = "";

    private final ExecutorService dbExecutor;
    private final AtomicBoolean firebaseSyncInProgress = new AtomicBoolean(false);
    private final MutableLiveData<Boolean> firebaseSyncState = new MutableLiveData<>(false);

    private InventoryRepository(Context context, int userId, String firebaseUid) {
        database = AppDatabase.getInstance(context);
        productDao = database.productDao();
        movementDao = database.movementDao();
        dbExecutor = Executors.newFixedThreadPool(4);
        currentUserId = userId;
        currentFirebaseUid = firebaseUid != null ? firebaseUid : "";

        // Referencias Firebase - persistence enabled en InventoryApplication
        usersRootRef = FirebaseDatabase.getInstance().getReference("users");

        refreshFirebaseReferences(firebaseUid);

        Log.i(TAG, "InventoryRepository inicializado en modo Offline-First");
    }

    public static InventoryRepository getInstance(Context context, int userId) {
        return getInstance(context, userId, "");
    }

    public static InventoryRepository getInstance(Context context, int userId, String firebaseUid) {
        if (instance == null) {
            synchronized (InventoryRepository.class) {
                if (instance == null) {
                    instance = new InventoryRepository(context.getApplicationContext(), userId, firebaseUid);
                }
            }
        } else if (instance.currentUserId != userId
                || !instance.currentFirebaseUid.equals(firebaseUid != null ? firebaseUid : "")) {
            instance.currentUserId = userId;
            instance.currentFirebaseUid = firebaseUid != null ? firebaseUid : "";
            instance.refreshFirebaseReferences(firebaseUid);
        }
        return instance;
    }

    // --- Productos ---

    public void refreshFromFirebase() {
        syncFromFirebaseUserData();
    }

    public LiveData<Boolean> getFirebaseSyncState() {
        return firebaseSyncState;
    }

    public LiveData<List<ProductEntity>> getAllProducts() {
        return productDao.getAllProducts(currentUserId);
    }

    public LiveData<ProductEntity> getProductById(int productId) {
        return productDao.getProductById(productId);
    }

    public LiveData<List<ProductEntity>> getLowStockProducts() {
        return productDao.getLowStockProducts(ProductEntity.LOW_STOCK_THRESHOLD, currentUserId);
    }

    public LiveData<Long> insertProduct(ProductEntity product) {
        MutableLiveData<Long> resultId = new MutableLiveData<>();
        dbExecutor.execute(() -> {
            product.setUserId(currentUserId);
            long id = productDao.insertProduct(product);
            if (id > 0) {
                product.setId((int) id);
            }
            Log.d(TAG, "Producto insertado con ID: " + id);

            if (id > 0) {
                // Persistir a Firebase como respaldo (modo offline-first)
                writeProductToFirebase(product);
            }
            resultId.postValue(id);
        });
        return resultId;
    }

    public void updateProduct(ProductEntity product) {
        dbExecutor.execute(() -> {
            product.setUserId(currentUserId);
            product.setUpdatedAt(System.currentTimeMillis());
            productDao.updateProduct(product);
            // Actualizar Firebase como respaldo
            writeProductToFirebase(product);
        });
    }

    public void deleteProduct(ProductEntity product) {
        dbExecutor.execute(() -> {
            String remoteId = product.getRemoteId();
            productDao.deleteProduct(product);
            Log.d(TAG, "Producto eliminado: " + product.getName());

            // Remover de Firebase si tiene remoteId
            if (userProductsRef != null && remoteId != null && !remoteId.trim().isEmpty()) {
                userProductsRef.child(remoteId).removeValue((error, ref) -> {
                    if (error != null) {
                        Log.e(TAG, "Error eliminando producto en Firebase: " + error.getMessage());
                    }
                });
            }
        });
    }

    // --- Movimientos ---

    public LiveData<Resource<Void>> registerMovement(
            int productId,
            int quantity,
            String movementType,
            String user,
            String notes) {
        MutableLiveData<Resource<Void>> result = new MutableLiveData<>();
        result.postValue(Resource.loading());

        dbExecutor.execute(() -> {
            try {
                long timestamp = System.currentTimeMillis();
                MovementEntity movement = applyMovementAtomically(
                        database, currentUserId, productId, quantity,
                        movementType, user, notes, timestamp);
                ProductEntity product = productDao.getProductByIdSync(productId, currentUserId);

                Log.d(TAG, String.format(
                        "Movimiento registrado — Tipo: %s | Producto: %s | %d → %d",
                        movementType, movement.getProductName(),
                        movement.getStockBefore(), movement.getStockAfter()));

                writeMovementToFirebase(movement, product);

                result.postValue(Resource.success(null));
            } catch (IllegalArgumentException e) {
                result.postValue(Resource.error(e.getMessage(), null));
            } catch (Exception e) {
                Log.e(TAG, "Error al registrar movimiento", e);
                result.postValue(Resource.error("Error interno: " + e.getMessage(), null));
            }
        });

        return result;
    }

    public LiveData<Resource<Boolean>> processPaymentEvent(PaymentEvent event) {
        MutableLiveData<Resource<Boolean>> result = new MutableLiveData<>();
        result.postValue(Resource.loading());

        dbExecutor.execute(() -> {
            try {
                List<MovementEntity> movements =
                        PaymentEventProcessor.processAndGetMovements(
                                database, currentUserId, event);

                for (MovementEntity movement : movements) {
                    ProductEntity product = productDao.getProductByIdSync(
                            movement.getProductId(), currentUserId);
                    writeMovementToFirebase(movement, product);
                }

                result.postValue(Resource.success(!movements.isEmpty()));
            } catch (RuntimeException error) {
                Log.e(TAG, "Error al procesar el evento de pago", error);
                result.postValue(Resource.error(error.getMessage(), null));
            }
        });

        return result;
    }

    public static MovementEntity applyMovementAtomically(
            AppDatabase database,
            int userId,
            int productId,
            int quantity,
            String movementType,
            String user,
            String notes,
            long timestamp) {
        final MovementEntity[] savedMovement = new MovementEntity[1];
        database.runInTransaction(() -> {
            if (quantity <= 0) {
                throw new IllegalArgumentException("La cantidad debe ser mayor a 0.");
            }
            if (!MovementEntity.TYPE_ENTRADA.equals(movementType)
                    && !MovementEntity.TYPE_SALIDA.equals(movementType)
                    && !MovementEntity.TYPE_MERMA.equals(movementType)) {
                throw new IllegalArgumentException("Tipo de movimiento inválido: " + movementType);
            }

            ProductEntity product = database.productDao()
                    .getProductByIdSync(productId, userId);
            if (product == null) {
                throw new IllegalArgumentException(
                        "Producto no encontrado o no pertenece al usuario actual.");
            }

            int stockBefore = product.getStock();
            int stockAfter;
            if (MovementEntity.TYPE_ENTRADA.equals(movementType)) {
                if (stockBefore > Integer.MAX_VALUE - quantity) {
                    throw new IllegalArgumentException(
                            "La entrada excede el máximo permitido de stock.");
                }
                stockAfter = stockBefore + quantity;
            } else {
                if (stockBefore < quantity) {
                    throw new IllegalArgumentException(
                            "Stock insuficiente. Stock actual: " + stockBefore
                                    + ", intentando restar: " + quantity);
                }
                stockAfter = stockBefore - quantity;
            }

            long updatedAt = timestamp > 0 ? timestamp : System.currentTimeMillis();
            int updatedRows = database.productDao().updateStockIfMatches(
                    productId, userId, stockBefore, stockAfter, updatedAt);
            if (updatedRows != 1) {
                throw new IllegalArgumentException(
                        "El stock cambió mientras se registraba el movimiento.");
            }

            MovementEntity movement = new MovementEntity();
            movement.setProductId(productId);
            movement.setProductName(product.getName());
            movement.setMovementType(movementType);
            movement.setQuantity(quantity);
            movement.setStockBefore(stockBefore);
            movement.setStockAfter(stockAfter);
            movement.setUser(user != null && !user.trim().isEmpty() ? user.trim() : "Sistema");
            movement.setNotes(notes);
            movement.setUserId(userId);
            movement.setTimestamp(updatedAt);

            long movementId = database.movementDao().insertMovement(movement);
            if (movementId <= 0) {
                throw new IllegalStateException("No se pudo registrar el movimiento.");
            }
            movement.setId((int) movementId);
            savedMovement[0] = movement;
        });
        return savedMovement[0];
    }

    static CancelledOutput cancelOutputMovementAtomically(
            AppDatabase database,
            int userId,
            int movementId,
            String reason,
            long cancelledAt) {
        final CancelledOutput[] result = new CancelledOutput[1];
        database.runInTransaction(() -> {
            MovementEntity movement = database.movementDao()
                    .getMovementByIdSync(movementId, userId);
            if (movement == null
                    || !MovementEntity.TYPE_SALIDA.equals(movement.getMovementType())) {
                throw new IllegalArgumentException("La salida ya no está disponible.");
            }
            if (movement.isCancelled()) {
                throw new IllegalArgumentException("Esta salida ya fue anulada.");
            }
            if (movement.getQuantity() <= 0) {
                throw new IllegalArgumentException("La cantidad de la salida no es válida.");
            }

            ProductEntity product = database.productDao()
                    .getProductByIdSync(movement.getProductId(), userId);
            if (product == null) {
                throw new IllegalArgumentException(
                        "No se encontró el producto asociado a esta salida.");
            }
            if (product.getStock() > Integer.MAX_VALUE - movement.getQuantity()) {
                throw new IllegalArgumentException(
                        "No se puede reponer la salida: el stock excedería el máximo permitido.");
            }

            int restoredStock = product.getStock() + movement.getQuantity();
            int updatedRows = database.productDao().updateStockIfMatches(
                    product.getId(), userId, product.getStock(),
                    restoredStock, cancelledAt);
            if (updatedRows != 1) {
                throw new IllegalArgumentException(
                        "El stock cambió mientras se anulaba la salida.");
            }

            int cancelledRows = database.movementDao().markOutputCancelled(
                    movementId, userId, reason, cancelledAt);
            if (cancelledRows != 1) {
                throw new IllegalArgumentException("Esta salida ya fue anulada.");
            }

            movement.setCancelled(true);
            movement.setCancelReason(reason);
            movement.setCancelledAt(cancelledAt);
            product.setStock(restoredStock);
            product.setUpdatedAt(cancelledAt);
            result[0] = new CancelledOutput(movement, product);
        });
        return result[0];
    }

    static final class CancelledOutput {
        final MovementEntity movement;
        final ProductEntity product;

        CancelledOutput(MovementEntity movement, ProductEntity product) {
            this.movement = movement;
            this.product = product;
        }
    }

    public LiveData<Resource<Void>> cancelOutputMovement(int movementId, String reason) {
        MutableLiveData<Resource<Void>> result = new MutableLiveData<>();
        result.postValue(Resource.loading());
        final int operationUserId = currentUserId;

        dbExecutor.execute(() -> {
            final MovementEntity[] movementToSync = new MovementEntity[1];
            final ProductEntity[] productToSync = new ProductEntity[1];
            try {
                String normalizedReason = reason == null ? "" : reason.trim();
                if (normalizedReason.isEmpty() || normalizedReason.length() > 120) {
                    throw new IllegalArgumentException("Indica un motivo de hasta 120 caracteres.");
                }

                CancelledOutput cancelled = cancelOutputMovementAtomically(
                        database, operationUserId, movementId, normalizedReason,
                        System.currentTimeMillis());
                movementToSync[0] = cancelled.movement;
                productToSync[0] = cancelled.product;

                // Actualizar Firebase como respaldo
                if (movementToSync[0] != null) {
                    writeMovementCancellationToFirebase(movementToSync[0], productToSync[0]);
                }
                result.postValue(Resource.success(null));
            } catch (IllegalArgumentException e) {
                result.postValue(Resource.error(e.getMessage(), null));
            } catch (Exception e) {
                Log.e(TAG, "Error al anular salida", e);
                result.postValue(Resource.error("No se pudo anular la salida.", null));
            }
        });
        return result;
    }

    // --- Firebase Sync (solo respaldo, modo offline-first) ---

    private void refreshFirebaseReferences(String firebaseUid) {
        if (firebaseUid == null || firebaseUid.trim().isEmpty()) {
            userProductsRef = null;
            userMovementsRef = null;
            currentFirebaseUid = "";
            return;
        }
        currentFirebaseUid = firebaseUid;
        usersRootRef.child(firebaseUid).keepSynced(true); // Firebase persistence
        userProductsRef = usersRootRef.child(firebaseUid).child("products");
        userMovementsRef = usersRootRef.child(firebaseUid).child("movements");
    }

    private void syncFromFirebaseUserData() {
        if (userProductsRef == null || userMovementsRef == null)
            return;
        if (!firebaseSyncInProgress.compareAndSet(false, true))
            return;
        firebaseSyncState.postValue(true);

        final DatabaseReference productsRef = userProductsRef;
        final DatabaseReference movementsRef = userMovementsRef;
        final int syncUserId = currentUserId;

        productsRef.addListenerForSingleValueEvent(new ValueEventListener() {
            @Override
            public void onDataChange(DataSnapshot snapshot) {
                dbExecutor.execute(() -> {
                    try {
                        for (DataSnapshot child : snapshot.getChildren()) {
                            try {
                                String remoteId = child.getKey();
                                if (remoteId == null || remoteId.trim().isEmpty())
                                    continue;

                                ProductEntity existing = productDao.getProductByRemoteIdSync(remoteId);
                                ProductEntity product = existing != null ? existing : new ProductEntity();

                                product.setRemoteId(remoteId);
                                product.setUserId(syncUserId);
                                product.setName(getStringValue(child, "name", ""));
                                product.setCategory(getStringValue(child, "category", ""));
                                product.setLocation(getStringValue(child, "location", ""));
                                product.setPrice(getDoubleValue(child, "price", 0.0));
                                product.setStock(getIntValue(child, "stock", 0));
                                product.setBulk(getBooleanValue(child, "bulk", false));
                                product.setBarcode(getStringValue(child, "barcode", null));
                                product.setImageUrl(getStringValue(child, "imageUrl", null));
                                product.setCreatedAt(getLongValue(child, "createdAt", System.currentTimeMillis()));
                                product.setUpdatedAt(getLongValue(child, "updatedAt", System.currentTimeMillis()));

                                if (existing != null) {
                                    product.setId(existing.getId());
                                    productDao.updateProduct(product);
                                } else {
                                    long insertedId = productDao.insertProduct(product);
                                    if (insertedId > 0) {
                                        product.setId((int) insertedId);
                                    }
                                }
                            } catch (Exception e) {
                                Log.w(TAG, "No se pudo importar producto Firebase", e);
                            }
                        }
                    } finally {
                        syncMovementsFromFirebase(movementsRef, syncUserId);
                    }
                });
            }

            @Override
            public void onCancelled(DatabaseError error) {
                Log.w(TAG, "Lectura de productos cancelada: " + error.getMessage());
                syncMovementsFromFirebase(userMovementsRef, currentUserId);
            }
        });
    }

    private void syncMovementsFromFirebase(DatabaseReference movementsRef, int syncUserId) {
        movementsRef.addListenerForSingleValueEvent(new ValueEventListener() {
            @Override
            public void onDataChange(DataSnapshot snapshot) {
                dbExecutor.execute(() -> {
                    try {
                        for (DataSnapshot child : snapshot.getChildren()) {
                            try {
                                String productRemoteId = getStringValue(child, "productRemoteId", "");
                                if (productRemoteId.trim().isEmpty())
                                    continue;

                                ProductEntity localProduct = productDao.getProductByRemoteIdSync(productRemoteId);
                                if (localProduct == null)
                                    continue;

                                long timestamp = getLongValue(child, "timestamp", 0L);
                                String productName = getStringValue(child, "productName", localProduct.getName());
                                String movementType = getStringValue(child, "movementType",
                                        MovementEntity.TYPE_ENTRADA);
                                int quantity = getIntValue(child, "quantity", 0);

                                MovementEntity existingMovement = movementDao.getMovementByFingerprint(
                                        syncUserId, timestamp, productName,
                                        movementType, quantity);
                                boolean cancelled = getBooleanValue(child, "isCancelled", false);
                                String cancelReason = getStringValue(child, "cancelReason", "");
                                long cancelledAt = getLongValue(child, "cancelledAt", 0L);
                                if (existingMovement != null) {
                                    if (existingMovement.getRemoteId() == null
                                            || existingMovement.getRemoteId().trim().isEmpty()) {
                                        movementDao.updateRemoteId(existingMovement.getId(), child.getKey());
                                    }
                                    if (cancelled && !existingMovement.isCancelled()) {
                                        movementDao.updateCancellationFromCloud(
                                                existingMovement.getId(), syncUserId, true,
                                                cancelReason, cancelledAt);
                                    }
                                    continue;
                                }

                                MovementEntity movement = new MovementEntity();
                                movement.setProductId(localProduct.getId());
                                movement.setProductName(productName);
                                movement.setMovementType(movementType);
                                movement.setQuantity(quantity);
                                movement.setStockBefore(getIntValue(child, "stockBefore", localProduct.getStock()));
                                movement.setStockAfter(getIntValue(child, "stockAfter", localProduct.getStock()));
                                movement.setUser(getStringValue(child, "user", "Sistema"));
                                movement.setNotes(getStringValue(child, "notes", ""));
                                movement.setTimestamp(timestamp > 0 ? timestamp : System.currentTimeMillis());
                                movement.setRemoteId(child.getKey());
                                movement.setCancelled(cancelled);
                                movement.setCancelReason(cancelReason);
                                movement.setCancelledAt(cancelledAt);

                                movementDao.insertMovementIgnore(movement);
                            } catch (Exception e) {
                                Log.w(TAG, "No se pudo importar movimiento Firebase", e);
                            }
                        }
                    } finally {
                        finishFirebaseSync();
                    }
                });
            }

            @Override
            public void onCancelled(DatabaseError error) {
                Log.w(TAG, "Lectura de movimientos cancelada: " + error.getMessage());
                finishFirebaseSync();
            }
        });
    }

    private void finishFirebaseSync() {
        firebaseSyncInProgress.set(false);
        firebaseSyncState.postValue(false);
    }

    // --- Utilidades de Firebase (escritura de respaldo) ---

    private void writeProductToFirebase(ProductEntity product) {
        if (userProductsRef == null || product == null)
            return;

        String remoteId = product.getRemoteId();
        if (remoteId == null || remoteId.trim().isEmpty()) {
            remoteId = userProductsRef.push().getKey();
            if (remoteId == null || remoteId.trim().isEmpty()) {
                return;
            }
            product.setRemoteId(remoteId);
            productDao.updateProduct(product);
        }

        final String remoteIdToWrite = remoteId;
        Map<String, Object> payload = new HashMap<>();
        payload.put("remoteId", remoteIdToWrite);
        payload.put("localId", product.getId());
        payload.put("name", product.getName());
        payload.put("category", product.getCategory());
        payload.put("location", product.getLocation());
        payload.put("price", product.getPrice());
        payload.put("stock", product.getStock());
        payload.put("bulk", product.isBulk());
        payload.put("barcode", product.getBarcode());
        payload.put("imageUrl", product.getImageUrl());
        payload.put("createdAt", product.getCreatedAt());
        payload.put("updatedAt", product.getUpdatedAt());
        payload.put("userId", currentUserId);

        userProductsRef.child(remoteIdToWrite).setValue(payload, (error, ref) -> {
            if (error != null) {
                Log.e(TAG, "Error guardando producto en Firebase: " + error.getMessage());
            } else {
                Log.d(TAG, "Producto sincronizado en Firebase: " + remoteIdToWrite);
            }
        });
    }

    private void writeMovementToFirebase(MovementEntity movement, ProductEntity product) {
        if (userMovementsRef == null)
            return;

        String movementRemoteId = movement.getRemoteId();
        if (movementRemoteId == null || movementRemoteId.trim().isEmpty()) {
            movementRemoteId = userMovementsRef.push().getKey();
        }
        if (movementRemoteId == null || movementRemoteId.trim().isEmpty()) {
            return;
        }
        final String remoteId = movementRemoteId;
        movement.setRemoteId(movementRemoteId);
        movementDao.updateRemoteId(movement.getId(), remoteId);

        Map<String, Object> payload = new HashMap<>();
        payload.put("remoteId", remoteId);
        payload.put("localId", movement.getId());
        payload.put("productId", movement.getProductId());
        payload.put("productRemoteId", product.getRemoteId());
        payload.put("productName", movement.getProductName());
        payload.put("movementType", movement.getMovementType());
        payload.put("quantity", movement.getQuantity());
        payload.put("stockBefore", movement.getStockBefore());
        payload.put("stockAfter", movement.getStockAfter());
        payload.put("user", movement.getUser());
        payload.put("notes", movement.getNotes());
        payload.put("timestamp", movement.getTimestamp());
        payload.put("userId", movement.getUserId());
        payload.put("isCancelled", movement.isCancelled());
        payload.put("cancelReason", movement.getCancelReason());
        payload.put("cancelledAt", movement.getCancelledAt());

        userMovementsRef.child(remoteId).setValue(payload, (error, ref) -> {
            if (error != null) {
                Log.e(TAG, "Error guardando movimiento en Firebase: " + error.getMessage());
            } else {
                Log.d(TAG, "Movimiento sincronizado en Firebase: " + remoteId);
            }
        });
    }

    private void logCancellationSyncError(DatabaseError error) {
        if (error != null) {
            Log.e(TAG, "Error anulando movimiento en Firebase: " + error.getMessage());
        }
    }

    private void writeMovementCancellationToFirebase(
            MovementEntity movement,
            ProductEntity product) {
        if (userMovementsRef == null || movement == null || product == null)
            return;

        Map<String, Object> cancellation = new HashMap<>();
        cancellation.put("isCancelled", true);
        cancellation.put("cancelReason", movement.getCancelReason());
        cancellation.put("cancelledAt", movement.getCancelledAt());
        String knownRemoteId = movement.getRemoteId();
        if (knownRemoteId != null && !knownRemoteId.trim().isEmpty()) {
            userMovementsRef.child(knownRemoteId).updateChildren(cancellation,
                    (error, ref) -> logCancellationSyncError(error));
            return;
        }

        userMovementsRef.orderByChild("timestamp").equalTo(movement.getTimestamp())
                .addListenerForSingleValueEvent(new ValueEventListener() {
                    @Override
                    public void onDataChange(DataSnapshot snapshot) {
                        String productName = movement.getProductName() == null
                                ? ""
                                : movement.getProductName();

                        DataSnapshot fallbackMatch = null;
                        for (DataSnapshot child : snapshot.getChildren()) {
                            String productRemoteId = getStringValue(child, "productRemoteId", "");
                            boolean sameProduct = productRemoteId.isEmpty()
                                    ? productName.equals(getStringValue(
                                            child, "productName", ""))
                                    : productRemoteId.equals(product.getRemoteId());
                            if (sameProduct
                                    && movement.getMovementType().equals(
                                            getStringValue(child, "movementType", ""))
                                    && movement.getQuantity() == getIntValue(
                                            child, "quantity", -1)
                                    && productName.equals(
                                            getStringValue(child, "productName", ""))) {
                                if (getIntValue(child, "localId", -1) == movement.getId()) {
                                    String remoteId = child.getKey();
                                    if (remoteId != null) {
                                        // Actualizar local ID en Room
                                        dbExecutor.execute(() -> movementDao.updateRemoteId(
                                                movement.getId(), remoteId));
                                    }
                                    child.getRef().updateChildren(cancellation,
                                            (error, ref) -> logCancellationSyncError(error));
                                    return;
                                }
                            }
                            if (fallbackMatch == null)
                                fallbackMatch = child;
                        }
                        if (fallbackMatch != null) {
                            String remoteId = fallbackMatch.getKey();
                            if (remoteId != null) {
                                dbExecutor.execute(() -> movementDao.updateRemoteId(
                                        movement.getId(), remoteId));
                            }
                            fallbackMatch.getRef().updateChildren(cancellation,
                                    (error, ref) -> logCancellationSyncError(error));
                        } else {
                            Log.w(TAG, "No se encontró el movimiento anulado en Firebase.");
                        }
                    }

                    @Override
                    public void onCancelled(DatabaseError error) {
                        Log.e(TAG, "Error buscando movimiento para anular en Firebase: "
                                + error.getMessage());
                    }
                });
    }

    // --- Utilidades helpers (igual que antes) ---

    private String getStringValue(DataSnapshot snapshot, String key, String fallback) {
        Object value = snapshot.child(key).getValue();
        if (value == null)
            return fallback;
        String text = String.valueOf(value).trim();
        return text.isEmpty() ? fallback : text;
    }

    private int getIntValue(DataSnapshot snapshot, String key, int fallback) {
        Object value = snapshot.child(key).getValue();
        if (value instanceof Number) {
            return ((Number) value).intValue();
        }
        if (value != null) {
            try {
                return Integer.parseInt(String.valueOf(value).trim());
            } catch (NumberFormatException ignored) {
                return fallback;
            }
        }
        return fallback;
    }

    private long getLongValue(DataSnapshot snapshot, String key, long fallback) {
        Object value = snapshot.child(key).getValue();
        if (value instanceof Number) {
            return ((Number) value).longValue();
        }
        if (value != null) {
            try {
                return Long.parseLong(String.valueOf(value).trim());
            } catch (NumberFormatException ignored) {
                return fallback;
            }
        }
        return fallback;
    }

    private double getDoubleValue(DataSnapshot snapshot, String key, double fallback) {
        Object value = snapshot.child(key).getValue();
        if (value instanceof Number) {
            return ((Number) value).doubleValue();
        }
        if (value != null) {
            try {
                return Double.parseDouble(String.valueOf(value).trim());
            } catch (NumberFormatException ignored) {
                return fallback;
            }
        }
        return fallback;
    }

    private boolean getBooleanValue(DataSnapshot snapshot, String key, boolean fallback) {
        Object value = snapshot.child(key).getValue();
        if (value instanceof Boolean) {
            return (Boolean) value;
        }
        if (value != null) {
            try {
                return Boolean.parseBoolean(String.valueOf(value).trim());
            } catch (NumberFormatException ignored) {
                return fallback;
            }
        }
        return fallback;
    }

    // --- Operaciones publicas ---

    public LiveData<List<ProductEntity>> searchProducts(String query) {
        return productDao.searchProducts(query, currentUserId);
    }

    public LiveData<List<MovementEntity>> getAllMovements() {
        return movementDao.getAllMovements(currentUserId);
    }

    public LiveData<List<MovementEntity>> getMovementsByType(String type) {
        return movementDao.getMovementsByType(type, currentUserId);
    }

    public LiveData<List<MovementEntity>> getMovementsByProduct(int productId) {
        return movementDao.getMovementsByProduct(productId, currentUserId);
    }

    public void lookupBarcode(String barcode, BarcodeLookupCallback callback) {
        if (barcode == null || barcode.trim().isEmpty()) {
            callback.onNotFound();
            return;
        }
        String cleanBarcode = barcode.trim();
        dbExecutor.execute(() -> {
            ProductEntity local = productDao.getProductByBarcodeSync(cleanBarcode);
            if (local != null) {
                callback.onLocalFound(local);
                return;
            }
            // En modo offline-first, intentamos búsqueda simple sin APIs externas
            // El catálogo OpenFoodFacts queda como opcional posterior
            callback.onNotFound();
        });
    }

    public interface BarcodeLookupCallback {
        void onLocalFound(ProductEntity product);

        void onRemoteFound(Object product);

        void onNotFound();
    }

    public LiveData<List<MovementEntity>> getMovementsByDateRange(
            long startTimestamp, long endTimestamp
    ) {
        return movementDao.getMovementsByDateRange(startTimestamp, endTimestamp, currentUserId);
    }

    public LiveData<Resource<OpenFoodFactsResponse>> fetchProductByBarcode(
            String barcode,
            String category
    ) {
        MutableLiveData<Resource<OpenFoodFactsResponse>> result = new MutableLiveData<>();
        result.postValue(Resource.loading());
        dbExecutor.execute(() -> {
            ProductEntity local = productDao.getProductByBarcodeSync(barcode);
            if (local != null) {
                result.postValue(Resource.success(new OpenFoodFactsResponse(
                        1, "Encontrado localmente", local.getName(), local.getPrice())));
            } else {
                result.postValue(Resource.error(
                        "Producto no encontrado localmente. Agrega el producto manualmente.",
                        null));
            }
        });
        return result;
    }

    public void cleanupNonPaidAndCancelledRecords() {
        movementDao.deleteAllCancelledMovements();
    }
}