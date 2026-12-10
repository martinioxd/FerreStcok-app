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
import com.example.myapplication.data.remote.RetrofitClient;
import com.example.myapplication.data.remote.api.OpenFoodFactsApi;
import com.example.myapplication.data.remote.mariadb.MariaDbSyncManager;
import com.example.myapplication.data.remote.model.OpenFoodFactsResponse;
import com.example.myapplication.util.Resource;
import com.google.firebase.database.DataSnapshot;
import com.google.firebase.database.DatabaseReference;
import com.google.firebase.database.FirebaseDatabase;
import com.google.firebase.database.DatabaseError;
import com.google.firebase.database.ValueEventListener;

import java.util.HashMap;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

public class InventoryRepository {

    private static final String TAG = "InventoryRepository";

    private static volatile InventoryRepository instance;

    private final AppDatabase database;
    private final ProductDao productDao;
    private final MovementDao movementDao;
    private final OpenFoodFactsApi openFoodFactsApi;
    private final OpenFoodFactsApi openProductsFactsApi;
    private final OpenFoodFactsApi openBeautyFactsApi;
    private final MariaDbSyncManager syncManager;
    private int currentUserId;
    private String currentFirebaseUid;

    private final DatabaseReference usersRootRef;
    private DatabaseReference userProductsRef;
    private DatabaseReference userMovementsRef;

    private final ExecutorService dbExecutor;
    private final AtomicBoolean firebaseSyncInProgress = new AtomicBoolean(false);
    private final MutableLiveData<Boolean> firebaseSyncState = new MutableLiveData<>(false);

    private InventoryRepository(Context context, int userId, String firebaseUid) {
        AppDatabase database = AppDatabase.getInstance(context);
        this.database = database;
        this.productDao = database.productDao();
        this.movementDao = database.movementDao();
        this.openFoodFactsApi = RetrofitClient.getInstance().getOpenFoodFactsApi();
        this.openProductsFactsApi = RetrofitClient.getInstance().getOpenProductsFactsApi();
        this.openBeautyFactsApi = RetrofitClient.getInstance().getOpenBeautyFactsApi();
        this.dbExecutor = Executors.newFixedThreadPool(4);
        this.syncManager = MariaDbSyncManager.getInstance();
        this.currentUserId = userId;
        this.currentFirebaseUid = firebaseUid != null ? firebaseUid : "";
        this.usersRootRef = FirebaseDatabase.getInstance().getReference("users");

        refreshFirebaseReferences();

        this.syncManager.syncFromMariaDb(this.productDao, this.movementDao);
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
            instance.refreshFirebaseReferences();
        }
        return instance;
    }

    public void refreshFromFirebase() {
        syncFromFirebaseUserData();
    }

    public LiveData<Boolean> getFirebaseSyncState() {
        return firebaseSyncState;
    }

    public LiveData<List<ProductEntity>> getAllProducts() {
        return productDao.getAllProducts(currentUserId);
    }

    public LiveData<MariaDbSyncManager.SyncResult> getSyncResult() {
        return syncManager.getSyncResult();
    }

    public LiveData<List<ProductEntity>> searchProducts(String query) {
        return productDao.searchProducts(query, currentUserId);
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
                writeProductToCloud(product);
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
            Log.d(TAG, "Producto actualizado: " + product.getName());
            writeProductToCloud(product);
        });
    }

    public void deleteProduct(ProductEntity product) {
        dbExecutor.execute(() -> {
            String remoteId = product.getRemoteId();
            productDao.deleteProduct(product);
            Log.d(TAG, "Producto eliminado: " + product.getName());

            if (userProductsRef != null && remoteId != null && !remoteId.trim().isEmpty()) {
                userProductsRef.child(remoteId).removeValue((error, ref) -> {
                    if (error != null) {
                        Log.e(TAG, "Error eliminando producto en Firebase: " + error.getMessage());
                    }
                });
            }
        });
    }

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
                ProductEntity product = productDao.getProductByIdSync(productId);
                if (product == null) {
                    result.postValue(Resource.error("Producto no encontrado con ID: " + productId, null));
                    return;
                }

                int stockBefore = product.getStock();
                int stockAfter;

                switch (movementType) {
                    case MovementEntity.TYPE_ENTRADA:
                        stockAfter = stockBefore + quantity;
                        break;
                    case MovementEntity.TYPE_SALIDA:
                    case MovementEntity.TYPE_MERMA:
                        if (stockBefore < quantity) {
                            result.postValue(Resource.error(
                                    "Stock insuficiente. Stock actual: " + stockBefore +
                                            ", intentando restar: " + quantity,
                                    null));
                            return;
                        }
                        stockAfter = Math.max(0, stockBefore - quantity);
                        break;
                    default:
                        result.postValue(Resource.error("Tipo de movimiento inválido: " + movementType, null));
                        return;
                }

                productDao.updateStock(productId, stockAfter, System.currentTimeMillis());

                MovementEntity movement = new MovementEntity();
                movement.setProductId(productId);
                movement.setProductName(product.getName());
                movement.setMovementType(movementType);
                movement.setQuantity(quantity);
                movement.setStockBefore(stockBefore);
                movement.setStockAfter(stockAfter);
                movement.setUser(user != null ? user : "Sistema");
                movement.setNotes(notes);
                movement.setUserId(currentUserId);

                long movementId = movementDao.insertMovement(movement);
                if (movementId > 0) {
                    movement.setId((int) movementId);
                }

                Log.d(TAG, String.format(
                        "Movimiento registrado — Tipo: %s | Producto: %s | %d → %d",
                        movementType, product.getName(), stockBefore, stockAfter));

                if (movementId > 0) {
                    writeMovementToCloud(movement, product);
                }

                result.postValue(Resource.success(null));

            } catch (Exception e) {
                Log.e(TAG, "Error al registrar movimiento", e);
                result.postValue(Resource.error("Error interno: " + e.getMessage(), null));
            }
        });

        return result;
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

                database.runInTransaction(() -> {
                    MovementEntity movement = movementDao.getMovementByIdSync(movementId, operationUserId);
                    if (movement == null
                            || !MovementEntity.TYPE_SALIDA.equals(movement.getMovementType())) {
                        throw new IllegalArgumentException("La salida ya no está disponible.");
                    }
                    if (movement.isCancelled()) {
                        throw new IllegalArgumentException("Esta salida ya fue anulada.");
                    }
                    String notes = movement.getNotes();
                    boolean isKhipuMovement = "Venta Khipu".equalsIgnoreCase(movement.getUser())
                            || (notes != null && (notes.startsWith("Pago ")
                                    || notes.toLowerCase(java.util.Locale.ROOT).contains("khipu")));
                    if (movement.getQuantity() <= 0) {
                        throw new IllegalArgumentException("La cantidad de la salida no es válida.");
                    }

                    long cancelledAt = System.currentTimeMillis();
                    int deleted = movementDao.deleteMovementById(movementId, operationUserId);
                    if (deleted != 1) {
                        throw new IllegalArgumentException("Esta salida ya fue anulada.");
                    }

                    if (isKhipuMovement) {
                        movement.setCancelled(true);
                        movement.setCancelReason(normalizedReason);
                        movement.setCancelledAt(cancelledAt);
                        movementToSync[0] = movement;
                        return;
                    }

                    ProductEntity product = productDao.getProductByIdSync(movement.getProductId());
                    if (product == null || product.getUserId() != operationUserId) {
                        throw new IllegalArgumentException(
                                "No se encontró el producto asociado a esta salida.");
                    }
                    if (product.getStock() > Integer.MAX_VALUE - movement.getQuantity()) {
                        throw new IllegalArgumentException(
                                "No se puede reponer la salida: el stock excedería el máximo permitido.");
                    }

                    if (movement.getStockBefore() > movement.getStockAfter()
                            && product.getStock() < movement.getStockBefore()) {
                        int restoredStock = Math.min(
                                movement.getStockBefore(),
                                product.getStock() + movement.getQuantity());
                        product.setStock(restoredStock);
                        product.setUpdatedAt(cancelledAt);
                        productDao.updateStock(product.getId(), restoredStock, cancelledAt);
                        productToSync[0] = product;
                    }

                    movement.setCancelled(true);
                    movement.setCancelReason(normalizedReason);
                    movement.setCancelledAt(cancelledAt);
                    movementToSync[0] = movement;
                });

                writeProductToCloud(productToSync[0]);
                writeMovementCancellationToCloud(movementToSync[0], productToSync[0]);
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

    private void refreshFirebaseReferences() {
        if (currentFirebaseUid == null || currentFirebaseUid.trim().isEmpty()) {
            userProductsRef = null;
            userMovementsRef = null;
            return;
        }
        userProductsRef = usersRootRef.child(currentFirebaseUid).child("products");
        userMovementsRef = usersRootRef.child(currentFirebaseUid).child("movements");
    }

    private void writeProductToCloud(ProductEntity product) {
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

        Map<String, Object> payload = new HashMap<>();
        payload.put("remoteId", remoteId);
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

        final String remoteIdFinal = remoteId;
        userProductsRef.child(remoteIdFinal).setValue(payload, (error, ref) -> {
            if (error != null) {
                Log.e(TAG, "Error guardando producto en Firebase: " + error.getMessage());
            } else {
                Log.d(TAG, "Producto sincronizado en Firebase: " + remoteIdFinal);
            }
        });
    }

    private void writeMovementToCloud(MovementEntity movement, ProductEntity product) {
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

    private void writeMovementCancellationToCloud(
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
                                        dbExecutor.execute(() -> movementDao.updateRemoteId(
                                                movement.getId(), remoteId));
                                    }
                                    child.getRef().updateChildren(cancellation,
                                            (error, ref) -> logCancellationSyncError(error));
                                    return;
                                }
                                if (fallbackMatch == null)
                                    fallbackMatch = child;
                            }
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

    private void logCancellationSyncError(DatabaseError error) {
        if (error != null) {
            Log.e(TAG, "Error sincronizando anulación: " + error.getMessage());
        }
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
                syncMovementsFromFirebase(movementsRef, syncUserId);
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
                                movement.setUserId(syncUserId);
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
            fetchFromBarcodeApis(cleanBarcode, 0, callback);
        });
    }

    private void fetchFromBarcodeApis(
            String barcode,
            int apiIndex,
            BarcodeLookupCallback callback) {
        OpenFoodFactsApi[] apis = {
                openProductsFactsApi,
                openFoodFactsApi,
                openBeautyFactsApi
        };
        if (apiIndex >= apis.length) {
            callback.onNotFound();
            return;
        }
        apis[apiIndex].getProductByBarcode(barcode).enqueue(new Callback<OpenFoodFactsResponse>() {
            @Override
            public void onResponse(
                    Call<OpenFoodFactsResponse> call,
                    Response<OpenFoodFactsResponse> response) {
                if (response.isSuccessful() && response.body() != null
                        && response.body().getStatus() == 1
                        && response.body().getProduct() != null) {
                    callback.onRemoteFound(response.body().getProduct());
                    return;
                }
                fetchFromBarcodeApis(barcode, apiIndex + 1, callback);
            }

            @Override
            public void onFailure(Call<OpenFoodFactsResponse> call, Throwable t) {
                Log.w(TAG, "Error consultando catálogo externo: " + t.getMessage());
                fetchFromBarcodeApis(barcode, apiIndex + 1, callback);
            }
        });
    }

    public interface BarcodeLookupCallback {
        void onLocalFound(ProductEntity product);

        void onRemoteFound(OpenFoodFactsResponse.Product product);

        void onNotFound();
    }

    public LiveData<Resource<OpenFoodFactsResponse>> fetchProductByBarcode(
            String barcode,
            String category
    ) {
        MutableLiveData<Resource<OpenFoodFactsResponse>> result = new MutableLiveData<>();
        result.postValue(Resource.loading());

        fetchProductFromCatalogs(barcode, getCatalogsForCategory(category), result);
        return result;
    }

    private List<OpenFoodFactsApi> getCatalogsForCategory(String category) {
        String normalizedCategory = category == null ? "" : category.toLowerCase(java.util.Locale.ROOT);
        if (normalizedCategory.contains("ferreter")
                || normalizedCategory.contains("farmacia")) {
            return java.util.Arrays.asList(
                    openProductsFactsApi,
                    openFoodFactsApi,
                    openBeautyFactsApi
            );
        }
        if (normalizedCategory.contains("piel")
                || normalizedCategory.contains("belleza")
                || normalizedCategory.contains("cuidado personal")) {
            return java.util.Arrays.asList(
                    openBeautyFactsApi,
                    openProductsFactsApi,
                    openFoodFactsApi
            );
        }
        return java.util.Arrays.asList(
                openFoodFactsApi,
                openProductsFactsApi,
                openBeautyFactsApi
        );
    }

    private void fetchProductFromCatalogs(
            String barcode,
            List<OpenFoodFactsApi> catalogs,
            MutableLiveData<Resource<OpenFoodFactsResponse>> result
    ) {
        List<Call<OpenFoodFactsResponse>> calls = new ArrayList<>(catalogs.size());
        for (OpenFoodFactsApi catalog : catalogs) {
            calls.add(catalog.getProductByBarcode(barcode));
        }

        AtomicInteger pendingRequests = new AtomicInteger(calls.size());
        AtomicBoolean requestCompleted = new AtomicBoolean(false);
        AtomicBoolean hadRequestFailure = new AtomicBoolean(false);

        for (Call<OpenFoodFactsResponse> productCall : calls) {
            productCall.enqueue(new Callback<OpenFoodFactsResponse>() {
                    @Override
                    public void onResponse(
                            Call<OpenFoodFactsResponse> call,
                            Response<OpenFoodFactsResponse> response
                    ) {
                        OpenFoodFactsResponse body = response.body();
                        if (response.isSuccessful() && body != null && body.isFound()) {
                            if (requestCompleted.compareAndSet(false, true)) {
                                Log.d(TAG, "Producto encontrado para código: " + barcode);
                                result.postValue(Resource.success(body));
                                for (Call<OpenFoodFactsResponse> pendingCall : calls) {
                                    if (pendingCall != call) {
                                        pendingCall.cancel();
                                    }
                                }
                            }
                            return;
                        }

                        boolean requestFailed = !response.isSuccessful() || body == null;
                        if (requestFailed) {
                            hadRequestFailure.set(true);
                            Log.w(TAG, "Error de catálogo HTTP " + response.code()
                                    + " al buscar código: " + barcode);
                        }
                        finishCatalogRequest(
                                pendingRequests,
                                requestCompleted,
                                hadRequestFailure,
                                result
                        );
                    }

                    @Override
                    public void onFailure(Call<OpenFoodFactsResponse> call, Throwable error) {
                        if (!call.isCanceled()) {
                            hadRequestFailure.set(true);
                            Log.w(TAG, "Fallo de red al buscar código: " + barcode, error);
                        }
                        finishCatalogRequest(
                                pendingRequests,
                                requestCompleted,
                                hadRequestFailure,
                                result
                        );
                    }
                });
        }
    }

    private void finishCatalogRequest(
            AtomicInteger pendingRequests,
            AtomicBoolean requestCompleted,
            AtomicBoolean hadRequestFailure,
            MutableLiveData<Resource<OpenFoodFactsResponse>> result
    ) {
        if (pendingRequests.decrementAndGet() == 0
                && requestCompleted.compareAndSet(false, true)) {
            String message = hadRequestFailure.get()
                    ? "No se pudo consultar el catálogo. Revisa tu conexión e intenta de nuevo."
                    : "Producto no encontrado en los catálogos. Completa los datos y agrega una imagen.";
            result.postValue(Resource.error(message, null));
        }
    }

    public void cleanupNonPaidAndCancelledRecords() {
        dbExecutor.execute(() -> {
            database.paymentDao().deleteAllCancelledPayments();
            movementDao.deleteAllCancelledMovements();
        });
    }

    public LiveData<List<MovementEntity>> getMovementsByDateRange(
            long startTimestamp, long endTimestamp
    ) {
        return movementDao.getMovementsByDateRange(startTimestamp, endTimestamp, currentUserId);
    }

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
            return Boolean.parseBoolean(String.valueOf(value).trim());
        }
        return fallback;
    }
}
