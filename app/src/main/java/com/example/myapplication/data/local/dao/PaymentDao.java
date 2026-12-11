package com.example.myapplication.data.local.dao;

import androidx.room.Dao;
import androidx.room.Insert;
import androidx.room.OnConflictStrategy;
import androidx.room.Query;

import com.example.myapplication.data.local.entity.PaymentEntity;

import java.util.List;

@Dao
public interface PaymentDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    void upsert(PaymentEntity payment);

    @Query("SELECT * FROM payments WHERE transaction_id = :transactionId AND user_id = :userId LIMIT 1")
    PaymentEntity getByTransactionId(String transactionId, int userId);

    @Query("UPDATE payments SET status = :status, updated_at = :updatedAt WHERE transaction_id = :transactionId")
    void updateStatus(String transactionId, String status, long updatedAt);

    @Query("UPDATE payments SET payment_id = :paymentId, payment_url = :paymentUrl, " +
            "status = 'EN_PROCESO', updated_at = :updatedAt " +
            "WHERE transaction_id = :transactionId AND user_id = :userId " +
            "AND status = 'PENDIENTE_SYNC'")
    int setInProgress(String transactionId, int userId, String paymentId, String paymentUrl,
                      long updatedAt);

    @Query("UPDATE payments SET status = 'CANCELADO', updated_at = :updatedAt " +
            "WHERE transaction_id = :transactionId AND user_id = :userId " +
            "AND status = 'PENDIENTE_SYNC' AND inventory_processed = 0 " +
            "AND (payment_id IS NULL OR payment_id = '')")
    int cancelQueuedPayment(String transactionId, int userId, long updatedAt);

    @Query("DELETE FROM payments WHERE transaction_id = :transactionId AND user_id = :userId AND inventory_processed = 0")
    int deleteCancelledPayment(String transactionId, int userId);

    @Query("DELETE FROM payments WHERE transaction_id = :transactionId AND user_id = :userId")
    int deleteByTransactionId(String transactionId, int userId);

    @Query("DELETE FROM payments WHERE LOWER(COALESCE(status, '')) NOT IN ('paid', 'completed', 'pagado', 'completado', 'done')")
    int deleteAllCancelledPayments();

    @Query("UPDATE payments SET status = 'PAGADO', inventory_processed = :inventoryProcessed, " +
            "updated_at = :updatedAt WHERE transaction_id = :transactionId AND user_id = :userId " +
            "AND status IN ('EN_PROCESO', 'PENDING')")
    int markCompleted(String transactionId, int userId, boolean inventoryProcessed, long updatedAt);

    @Query("SELECT * FROM payments WHERE status = 'PENDIENTE_SYNC' AND user_id = :userId " +
            "ORDER BY created_at DESC LIMIT 1")
    PaymentEntity getLatestPendingSync(int userId);

    @Query("SELECT * FROM payments WHERE status IN ('EN_PROCESO', 'PENDING') AND user_id = :userId " +
            "ORDER BY created_at DESC LIMIT 1")
    PaymentEntity getLatestInProcess(int userId);

    @Query("SELECT * FROM payments WHERE UPPER(COALESCE(status, '')) IN ('PAID', 'COMPLETED', 'PAGADO', 'COMPLETADO') AND user_id = :userId " +
            "AND created_at BETWEEN :startTimestamp AND :endTimestamp ORDER BY created_at DESC")
    List<PaymentEntity> getCompletedPayments(long startTimestamp, long endTimestamp, int userId);

    @Query("SELECT COALESCE(SUM(amount), 0) FROM payments WHERE user_id = :userId " +
            "AND status IN ('PAGADO', 'DONE', 'PAID')")
    long getTotalPaidAmount(int userId);

    @Query("SELECT * FROM payments WHERE user_id = :userId ORDER BY created_at DESC")
    List<PaymentEntity> getAllPaymentsForReport(int userId);
}
