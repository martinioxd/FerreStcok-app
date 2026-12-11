package com.example.myapplication.network;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import androidx.annotation.NonNull;

import com.example.myapplication.config.AppConfigManager;
import com.example.myapplication.data.local.AppDatabase;
import com.example.myapplication.data.local.dao.MovementDao;
import com.example.myapplication.data.local.dao.PaymentDao;
import com.example.myapplication.data.local.dao.ProductDao;
import com.example.myapplication.data.local.entity.MovementEntity;
import com.example.myapplication.data.local.entity.PaymentEntity;
import com.example.myapplication.data.local.entity.ProductEntity;
import com.example.myapplication.data.local.entity.SaleMovementRow;
import com.example.myapplication.network.api.ApiService;
import com.example.myapplication.network.model.CreatePaymentRequest;
import com.example.myapplication.network.model.CreatePaymentResponse;
import com.example.myapplication.network.model.PaymentStatusResponse;
import com.google.firebase.database.DatabaseReference;
import com.google.firebase.database.FirebaseDatabase;

import java.io.IOException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class PaymentRepository {

    private static final String TAG = "PaymentRepository";
    private static final String STATUS_PENDING_SYNC = "PENDIENTE_SYNC";
    private static final String STATUS_IN_PROCESS = "EN_PROCESO";
    private static final String STATUS_PAID = "PAGADO";
    private static final String STATUS_REJECTED = "RECHAZADO";
    private static final String STATUS_LEGACY_PENDING = "PENDING";
    private final AppConfigManager config;
    private final AppDatabase database;
    private final PaymentDao paymentDao;
    private final MovementDao movementDao;
    private final ProductDao productDao;
    private final int userId;
    private final String firebaseUid;
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final DatabaseReference firebasePayments;
    private final DatabaseReference firebaseProducts;

    public PaymentRepository(Context context, int userId, String firebaseUid) {
        Context appContext = context.getApplicationContext();
        config = new AppConfigManager(appContext);
        database = AppDatabase.getInstance(appContext);
        paymentDao = database.paymentDao();
        movementDao = database.movementDao();
        productDao = database.productDao();
        this.userId = userId;
        this.firebaseUid = firebaseUid == null ? "" : firebaseUid.trim();
        firebasePayments = this.firebaseUid.isEmpty()
                ? null
                : FirebaseDatabase.getInstance().getReference("users")
                        .child(this.firebaseUid).child("payments");
        firebaseProducts = this.firebaseUid.isEmpty()
                ? null
                : FirebaseDatabase.getInstance().getReference("users")
                        .child(this.firebaseUid).child("products");
    }

    public void createPayment(
            int amount,
            String subject,
            int productId,
            int quantity,
            PaymentCallback callback
    ) {
        executor.execute(() -> {
            long now = System.currentTimeMillis();
            PaymentEntity payment = new PaymentEntity();
            payment.setTransactionId(UUID.randomUUID().toString());
            payment.setAmount(amount);
            payment.setSubject(subject);
            payment.setUserId(userId);
            payment.setBackendMode(true);
            payment.setProductId(productId);
            payment.setQuantity(quantity);
            payment.setInventoryProcessed(false);
            payment.setStatus(STATUS_PENDING_SYNC);
            payment.setCreatedAt(now);
            payment.setUpdatedAt(now);
            try {
                persistPaymentIntent(payment);
            } catch (RuntimeException error) {
                Log.e(TAG, "No se pudo guardar el intento de pago local.", error);
                postError(callback, "No se pudo guardar el intento: " + error.getLocalizedMessage());
                return;
            }

            syncToFirebase(payment);
            try {
                PaymentEntity remotePayment = createViaBackend(payment);
                saveInProgress(payment, remotePayment);
                syncToFirebase(payment);
                postSuccess(callback, payment);
            } catch (IOException error) {
                Log.w(TAG, "La venta quedó en cola local porque no se pudo sincronizar con Khipu.",
                        error);
                String message = "No se pudo confirmar la creación del pago en Khipu ("
                        + formatExceptionMessage(error)
                        + "). La venta quedó guardada localmente para reintentar; "
                        + "todavía no figura como pago confirmado y no se descontó el stock.";
                queuePendingPayment(payment, callback, message);
            } catch (IllegalArgumentException error) {
                Log.e(TAG, "La venta quedó en cola local por una configuración inválida.", error);
                queuePendingPayment(payment, callback,
                        "Venta pendiente guardada localmente; no se descontó el stock. "
                                + "Revisa la URL HTTPS del backend ("
                                + formatExceptionMessage(error) + ").");
            } catch (RuntimeException error) {
                Log.e(TAG, "La venta quedó en cola local tras un error de sincronización.", error);
                queuePendingPayment(payment, callback,
                        "Venta pendiente guardada localmente; no se descontó el stock. "
                                + "Error de red/sincronización: " + formatExceptionMessage(error));
            }
        });
    }

    public void verifyLatestPending(boolean syncQueuedPayment, StatusCallback callback) {
        executor.execute(() -> {
            try {
                PaymentEntity payment = syncQueuedPayment
                        ? paymentDao.getLatestPendingSync(userId) : null;
                if (payment != null) {
                    PaymentEntity remotePayment = createViaBackend(payment);
                    saveInProgress(payment, remotePayment);
                    syncToFirebase(payment);
                    postStatus(callback, payment, true, true);
                    return;
                }

                payment = paymentDao.getLatestInProcess(userId);
                if (payment == null) {
                    postStatus(callback, null, false, false);
                    return;
                }
                String previousStatus = payment.getStatus();
                String updatedStatus = fetchBackendStatus(payment);
                boolean changed = !updatedStatus.equals(payment.getStatus());
                if (STATUS_PAID.equals(updatedStatus)) {
                    payment = markPaymentCompleted(payment);
                    changed = !STATUS_PAID.equals(previousStatus);
                    payment.setStatus(STATUS_PAID);
                    payment.setUpdatedAt(System.currentTimeMillis());
                    if (changed) {
                        syncToFirebase(payment);
                    }
                } else if (STATUS_REJECTED.equals(updatedStatus)) {
                    // Khipu rechazó o canceló el pago: borrar registro local y de Firebase.
                    paymentDao.deleteByTransactionId(payment.getTransactionId(), userId);
                    if (firebasePayments != null) {
                        firebasePayments.child(payment.getTransactionId()).removeValue();
                    }
                    payment = null;
                    changed = true;
                } else if (changed) {
                    paymentDao.updateStatus(payment.getTransactionId(), updatedStatus,
                            System.currentTimeMillis());
                    payment.setStatus(updatedStatus);
                    payment.setUpdatedAt(System.currentTimeMillis());
                    syncToFirebase(payment);
                }
                postStatus(callback, payment, changed, false);
            } catch (IOException | IllegalArgumentException error) {
                postStatusError(callback, error.getLocalizedMessage());
            } catch (RuntimeException error) {
                Log.e(TAG, "No se pudo verificar el pago pendiente.", error);
                postStatusError(callback, "No se pudo verificar el pago: "
                        + error.getLocalizedMessage());
            }
        });
    }

    public void hasCancelableQueuedPayment(CancelablePaymentCallback callback) {
        executor.execute(() -> {
            PaymentEntity payment = paymentDao.getLatestPendingSync(userId);
            boolean cancelable = payment != null
                    && !payment.isInventoryProcessed()
                    && isBlank(payment.getPaymentId());
            mainHandler.post(() -> callback.onChecked(cancelable));
        });
    }

    public void cancelLatestQueuedPayment(CancelPaymentCallback callback) {
        executor.execute(() -> {
            try {
                PaymentEntity payment = paymentDao.getLatestPendingSync(userId);
                if (payment == null || payment.isInventoryProcessed()
                        || !isBlank(payment.getPaymentId())) {
                    mainHandler.post(() -> callback.onCancelled(false,
                            "No hay una venta en cola que se pueda cancelar."));
                    return;
                }

                if (config.isUsingServerBackend() && !isBlank(payment.getTransactionId())) {
                    try {
                        RetrofitClient.getApiService(config.getBackendBaseUrl())
                                .cancelSale(payment.getTransactionId())
                                .execute();
                    } catch (IOException | RuntimeException backendError) {
                        Log.w(TAG, "No se pudo notificar la cancelación al backend.", backendError);
                    }
                }

                if (paymentDao.deleteCancelledPayment(payment.getTransactionId(), userId) != 1) {
                    mainHandler.post(() -> callback.onCancelled(false,
                            "La venta cambió de estado; consulta su pago antes de continuar."));
                    return;
                }
                mainHandler.post(() -> callback.onCancelled(true,
                        "Venta cancelada y eliminada. El stock no fue descontado."));
            } catch (RuntimeException error) {
                Log.e(TAG, "No se pudo cancelar la venta pendiente.", error);
                mainHandler.post(() -> callback.onCancelled(false,
                        "No se pudo cancelar la venta: " + error.getLocalizedMessage()));
            }
        });
    }

    public void loadLocalReport(long from, long to, int userId, ReportCallback callback) {
        executor.execute(() -> {
            try {
                paymentDao.deleteAllCancelledPayments();
                movementDao.deleteAllCancelledMovements();
                List<PaymentEntity> payments =
                        paymentDao.getCompletedPayments(from, to, userId);
                List<SaleMovementRow> movements =
                        movementDao.getSaleMovements(from, to, userId);
                mainHandler.post(() -> callback.onLoaded(payments, movements));
            } catch (RuntimeException error) {
                Log.e(TAG, "No se pudo leer el reporte local.", error);
                mainHandler.post(() -> callback.onError(
                        "No se pudo leer el reporte local: " + error.getLocalizedMessage()));
            }
        });
    }

    private void persistPaymentIntent(PaymentEntity payment) {
        database.runInTransaction(() -> {
            paymentDao.upsert(payment);
        });
    }

    private void queuePendingPayment(
            PaymentEntity payment,
            PaymentCallback callback,
            String message
    ) {
        try {
            PaymentEntity queued = recordPendingPayment(payment);
            syncToFirebase(queued);
            postQueued(callback, queued, message);
        } catch (RuntimeException error) {
            Log.e(TAG, "No se pudo guardar el pago pendiente.", error);
            postError(callback, "El intento quedó guardado, pero no se pudo actualizar su estado: "
                    + error.getLocalizedMessage());
        }
    }

    private PaymentEntity recordPendingPayment(PaymentEntity payment) {
        PaymentEntity[] queuedPayment = new PaymentEntity[1];
        long updatedAt = System.currentTimeMillis();
        database.runInTransaction(() -> {
            PaymentEntity current = paymentDao.getByTransactionId(
                    payment.getTransactionId(), userId);
            if (current == null) {
                throw new IllegalStateException("No se encontró el intento local de venta.");
            }
            if (current.isInventoryProcessed()) {
                queuedPayment[0] = current;
                return;
            }

            current.setStatus(STATUS_PENDING_SYNC);
            current.setUpdatedAt(updatedAt);
            paymentDao.upsert(current);
            queuedPayment[0] = current;
        });
        return queuedPayment[0];
    }

    private PaymentEntity createViaBackend(PaymentEntity payment) throws IOException {
        if (isBlank(config.getBackendBaseUrl())) {
            throw new IllegalArgumentException(
                    "Configura la URL HTTPS del backend antes de sincronizar pagos.");
        }
        ApiService api = RetrofitClient.getApiService(config.getBackendBaseUrl());
        retrofit2.Response<CreatePaymentResponse> response =
                api.createKhipuPayment(new CreatePaymentRequest(
                        payment.getAmount(), payment.getSubject(), payment.getTransactionId()
                )).execute();
        if (!response.isSuccessful() || response.body() == null) {
            throw new IOException("El backend rechazó la creación del pago (HTTP "
                    + response.code() + ").");
        }
        CreatePaymentResponse body = response.body();
        if (isBlank(body.transactionId) || !payment.getTransactionId().equals(body.transactionId)
                || isBlank(body.paymentId) || isBlank(body.paymentUrl)) {
            throw new IOException("El backend devolvió datos de pago incompletos.");
        }
        PaymentEntity remotePayment = new PaymentEntity();
        remotePayment.setTransactionId(body.transactionId);
        remotePayment.setPaymentId(body.paymentId);
        remotePayment.setPaymentUrl(body.paymentUrl);
        return remotePayment;
    }

    private void saveInProgress(PaymentEntity localPayment, PaymentEntity remotePayment)
            throws IOException {
        long updatedAt = System.currentTimeMillis();
        if (paymentDao.setInProgress(localPayment.getTransactionId(), userId,
                remotePayment.getPaymentId(), remotePayment.getPaymentUrl(), updatedAt) != 1) {
            throw new IOException("No se pudo actualizar el pago local después de sincronizarlo.");
        }
        localPayment.setPaymentId(remotePayment.getPaymentId());
        localPayment.setPaymentUrl(remotePayment.getPaymentUrl());
        localPayment.setStatus(STATUS_IN_PROCESS);
        localPayment.setUpdatedAt(updatedAt);
    }

    private String fetchBackendStatus(PaymentEntity payment) throws IOException {
        ApiService api = RetrofitClient.getApiService(config.getBackendBaseUrl());
        retrofit2.Response<PaymentStatusResponse> response =
                api.getPaymentStatus(payment.getTransactionId()).execute();
        if (!response.isSuccessful() || response.body() == null) {
            throw new IOException("No se pudo consultar el backend (HTTP "
                    + response.code() + ").");
        }
        String status = response.body().status;
        if ("PAID".equalsIgnoreCase(status) || "DONE".equalsIgnoreCase(status)) {
            return STATUS_PAID;
        }
        if ("CREATE_FAILED".equalsIgnoreCase(status) || "REJECTED".equalsIgnoreCase(status)
                || "CANCELLED".equalsIgnoreCase(status) || "CANCELED".equalsIgnoreCase(status)
                || "EXPIRED".equalsIgnoreCase(status)) {
            return STATUS_REJECTED;
        }
        return STATUS_IN_PROCESS;
    }

    private PaymentEntity markPaymentCompleted(PaymentEntity payment) {
        PaymentEntity[] completed = new PaymentEntity[1];
        long updatedAt = System.currentTimeMillis();
        database.runInTransaction(() -> {
            PaymentEntity current = paymentDao.getByTransactionId(
                    payment.getTransactionId(), userId);
            if (current == null) {
                throw new IllegalStateException("No se encontró el pago confirmado en Room.");
            }
            if (!STATUS_IN_PROCESS.equals(current.getStatus())
                    && !STATUS_LEGACY_PENDING.equals(current.getStatus())) {
                completed[0] = current;
                return;
            }

            boolean inventoryProcessed = current.isInventoryProcessed();
            if (!inventoryProcessed) {
                ProductEntity product = productDao.getProductByIdSync(current.getProductId());
                inventoryProcessed = product != null
                        && product.getUserId() == userId
                        && current.getQuantity() > 0
                        && product.getStock() >= current.getQuantity();
                if (inventoryProcessed) {
                    int stockBefore = product.getStock();
                    int stockAfter = Math.max(0, stockBefore - current.getQuantity());
                    productDao.updateStock(product.getId(), stockAfter, updatedAt);

                    if (!firebaseUid.isEmpty() && firebaseProducts != null) {
                        String remoteId = product.getRemoteId();
                        if (remoteId == null || remoteId.trim().isEmpty()) {
                            remoteId = String.valueOf(product.getId());
                        }
                        Map<String, Object> stockPayload = new HashMap<>();
                        stockPayload.put("stock", stockAfter);
                        stockPayload.put("updatedAt", updatedAt);
                        firebaseProducts.child(remoteId).updateChildren(stockPayload,
                                (error, ref) -> {
                                    if (error != null) {
                                        Log.e(TAG,
                                                "No se pudo sincronizar el stock del producto con Firebase.",
                                                error.toException());
                                    }
                                });
                    }

                    MovementEntity movement = new MovementEntity();
                    movement.setProductId(product.getId());
                    movement.setProductName(product.getName());
                    movement.setMovementType(MovementEntity.TYPE_SALIDA);
                    movement.setQuantity(current.getQuantity());
                    movement.setStockBefore(stockBefore);
                    movement.setStockAfter(stockAfter);
                    movement.setUser("Venta Khipu");
                    movement.setNotes("Pago " + current.getTransactionId());
                    movement.setTimestamp(updatedAt);
                    movement.setUserId(userId);
                    movementDao.insertMovement(movement);
                }
            }

            if (paymentDao.markCompleted(current.getTransactionId(), userId,
                    inventoryProcessed, updatedAt) != 1) {
                throw new IllegalStateException("No se pudo guardar la confirmación del pago.");
            }
            current.setStatus(STATUS_PAID);
            current.setInventoryProcessed(inventoryProcessed);
            current.setUpdatedAt(updatedAt);
            completed[0] = current;
        });
        return completed[0];
    }

    private void syncToFirebase(PaymentEntity payment) {
        if (firebasePayments == null) {
            Log.w(TAG, "No se sincronizó el pago: la sesión no tiene Firebase UID.");
            return;
        }
        Map<String, Object> values = new HashMap<>();
        values.put("transactionId", payment.getTransactionId());
        values.put("paymentId", payment.getPaymentId());
        values.put("amount", payment.getAmount());
        values.put("subject", payment.getSubject());
        values.put("status", payment.getStatus());
        values.put("paymentUrl", payment.getPaymentUrl());
        values.put("createdAt", payment.getCreatedAt());
        values.put("updatedAt", payment.getUpdatedAt());
        values.put("backendMode", payment.isBackendMode());
        values.put("productId", payment.getProductId());
        values.put("quantity", payment.getQuantity());
        values.put("inventoryProcessed", payment.isInventoryProcessed());
        firebasePayments.child(payment.getTransactionId()).setValue(values, (error, ref) -> {
            if (error != null) {
                Log.e(TAG, "No se pudo sincronizar el pago con Firebase.", error.toException());
            }
        });
    }

    private void postSuccess(PaymentCallback callback, PaymentEntity payment) {
        mainHandler.post(() -> callback.onCreated(payment));
    }

    private void postQueued(PaymentCallback callback, PaymentEntity payment, String message) {
        mainHandler.post(() -> callback.onQueued(payment, message));
    }

    private void postError(PaymentCallback callback, String message) {
        mainHandler.post(() -> callback.onError(
                isBlank(message) ? "No se pudo crear el pago." : message));
    }

    private void postStatus(
            StatusCallback callback,
            PaymentEntity payment,
            boolean changed,
            boolean openPayment
    ) {
        mainHandler.post(() -> callback.onVerified(payment, changed, openPayment));
    }

    private void postStatusError(StatusCallback callback, String message) {
        mainHandler.post(() -> callback.onError(
                isBlank(message) ? "No se pudo verificar el pago." : message));
    }

    private static boolean isBlank(String value) {
        return value == null || value.trim().isEmpty();
    }

    private static String formatExceptionMessage(Throwable error) {
        if (error == null) return "Error desconocido";
        String type = error.getClass().getSimpleName();
        String detail = error.getLocalizedMessage();
        if (isBlank(detail)) {
            detail = error.getMessage();
        }
        return isBlank(detail) ? type : type + ": " + detail;
    }

    public interface PaymentCallback {
        void onCreated(@NonNull PaymentEntity payment);
        void onQueued(@NonNull PaymentEntity payment, @NonNull String message);
        void onError(@NonNull String message);
    }

    public interface StatusCallback {
        void onVerified(PaymentEntity payment, boolean changed, boolean openPayment);
        void onError(@NonNull String message);
    }

    public interface CancelablePaymentCallback {
        void onChecked(boolean cancelable);
    }

    public interface CancelPaymentCallback {
        void onCancelled(boolean cancelled, @NonNull String message);
    }

    public interface ReportCallback {
        void onLoaded(List<PaymentEntity> payments, List<SaleMovementRow> movements);
        void onError(@NonNull String message);
    }
}
