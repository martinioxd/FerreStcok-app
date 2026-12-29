package com.example.myapplication.data.local.entity;

import androidx.annotation.NonNull;
import androidx.room.ColumnInfo;
import androidx.room.Entity;
import androidx.room.PrimaryKey;

@Entity(tableName = "processed_payment_events")
public class ProcessedPaymentEventEntity {

    @PrimaryKey
    @NonNull
    @ColumnInfo(name = "external_payment_id")
    private String externalPaymentId = "";

    @ColumnInfo(name = "source")
    private String source;

    @ColumnInfo(name = "status")
    private String status;

    @ColumnInfo(name = "received_at")
    private long receivedAt;

    @ColumnInfo(name = "processed_at")
    private long processedAt;

    @ColumnInfo(name = "error_message")
    private String errorMessage;

    @NonNull
    public String getExternalPaymentId() {
        return externalPaymentId;
    }

    public void setExternalPaymentId(@NonNull String externalPaymentId) {
        this.externalPaymentId = externalPaymentId;
    }

    public String getSource() {
        return source;
    }

    public void setSource(String source) {
        this.source = source;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public long getReceivedAt() {
        return receivedAt;
    }

    public void setReceivedAt(long receivedAt) {
        this.receivedAt = receivedAt;
    }

    public long getProcessedAt() {
        return processedAt;
    }

    public void setProcessedAt(long processedAt) {
        this.processedAt = processedAt;
    }

    public String getErrorMessage() {
        return errorMessage;
    }

    public void setErrorMessage(String errorMessage) {
        this.errorMessage = errorMessage;
    }
}
