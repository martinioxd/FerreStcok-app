package com.example.myapplication.data.local.dao;

import androidx.room.Dao;
import androidx.room.Insert;
import androidx.room.OnConflictStrategy;
import androidx.room.Query;

import com.example.myapplication.data.local.entity.ProcessedPaymentEventEntity;

@Dao
public interface ProcessedPaymentEventDao {

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    long insertIgnore(ProcessedPaymentEventEntity event);

    @Query("SELECT * FROM processed_payment_events "
            + "WHERE external_payment_id = :externalPaymentId LIMIT 1")
    ProcessedPaymentEventEntity getByExternalPaymentId(String externalPaymentId);

    @Query("UPDATE processed_payment_events "
            + "SET status = :status, processed_at = :processedAt, error_message = :errorMessage "
            + "WHERE external_payment_id = :externalPaymentId")
    int markProcessed(String externalPaymentId, String status,
                      long processedAt, String errorMessage);
}
