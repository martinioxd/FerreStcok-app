package com.example.myapplication.data.payment;

import com.example.myapplication.data.local.AppDatabase;
import com.example.myapplication.data.local.entity.ProcessedPaymentEventEntity;
import com.example.myapplication.data.local.entity.ProductEntity;
import com.example.myapplication.data.local.entity.MovementEntity;
import com.example.myapplication.data.repository.InventoryRepository;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public final class PaymentEventProcessor {

    private PaymentEventProcessor() {
    }

    public static boolean shouldIgnoreExistingEvent(String status) {
        return status != null;
    }

    public static boolean process(AppDatabase database, int userId, PaymentEvent event) {
        return !processAndGetMovements(database, userId, event).isEmpty();
    }

    public static List<MovementEntity> processAndGetMovements(
            AppDatabase database,
            int userId,
            PaymentEvent event) {
        if (database == null || event == null
                || event.getStatus() != PaymentEventStatus.CONFIRMED) {
            return Collections.emptyList();
        }

        final List<MovementEntity> movements = new ArrayList<>();
        try {
            database.runInTransaction(() -> {
                ProcessedPaymentEventEntity existing =
                        database.processedPaymentEventDao()
                                .getByExternalPaymentId(event.getExternalPaymentId());
                if (existing != null
                        && shouldIgnoreExistingEvent(existing.getStatus())) {
                    return;
                }

                ProcessedPaymentEventEntity claim =
                        existing != null
                                ? existing
                                : new ProcessedPaymentEventEntity();
                claim.setExternalPaymentId(event.getExternalPaymentId());
                claim.setSource(event.getSource().name());
                claim.setStatus("PROCESSING");
                claim.setReceivedAt(event.getOccurredAt());
                claim.setProcessedAt(0);
                claim.setErrorMessage(null);

                if (existing == null) {
                    database.processedPaymentEventDao().insertIgnore(claim);
                    ProcessedPaymentEventEntity claimed =
                            database.processedPaymentEventDao()
                                    .getByExternalPaymentId(event.getExternalPaymentId());
                    if (claimed == null
                            || !"PROCESSING".equals(claimed.getStatus())) {
                        return;
                    }
                } else {
                    database.processedPaymentEventDao().markProcessed(
                            event.getExternalPaymentId(),
                            "PROCESSING",
                            0,
                            null);
                }

                long timestamp = System.currentTimeMillis();
                for (PaymentEventItem item : event.getItems()) {
                    ProductEntity product = resolveProduct(database, userId, item);
                    if (product == null) {
                        throw new IllegalArgumentException(
                                "El producto del pago no existe o no pertenece al usuario.");
                    }

                    MovementEntity movement = InventoryRepository.applyMovementAtomically(
                            database,
                            userId,
                            product.getId(),
                            item.getQuantity(),
                            MovementEntity.TYPE_SALIDA,
                            "Pago " + event.getExternalPaymentId(),
                            "Descuento automatico desde " + event.getSource().name(),
                            timestamp);
                    movements.add(movement);
                }

                database.processedPaymentEventDao().markProcessed(
                        event.getExternalPaymentId(),
                        "CONFIRMED",
                        timestamp,
                        null);
            });
        } catch (RuntimeException error) {
            recordFailure(database, event, error.getMessage());
            movements.clear();
            return Collections.emptyList();
        }

        return new ArrayList<>(movements);
    }

    private static ProductEntity resolveProduct(
            AppDatabase database,
            int userId,
            PaymentEventItem item) {
        if (item.getProductId() > 0) {
            return database.productDao()
                    .getProductByIdSync(item.getProductId(), userId);
        }
        return database.productDao()
                .getProductByBarcodeSync(item.getBarcode(), userId);
    }

    private static void recordFailure(
            AppDatabase database,
            PaymentEvent event,
            String message) {
        long timestamp = System.currentTimeMillis();
        ProcessedPaymentEventEntity failed = new ProcessedPaymentEventEntity();
        failed.setExternalPaymentId(event.getExternalPaymentId());
        failed.setSource(event.getSource().name());
        failed.setStatus("FAILED");
        failed.setReceivedAt(event.getOccurredAt());
        failed.setProcessedAt(timestamp);
        failed.setErrorMessage(message);
        database.processedPaymentEventDao().insertIgnore(failed);
        database.processedPaymentEventDao().markProcessed(
                event.getExternalPaymentId(),
                "FAILED",
                timestamp,
                message);
    }
}
