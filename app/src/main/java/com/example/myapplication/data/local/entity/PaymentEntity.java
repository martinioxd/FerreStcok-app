package com.example.myapplication.data.local.entity;

import androidx.annotation.NonNull;
import androidx.room.ColumnInfo;
import androidx.room.Entity;
import androidx.room.PrimaryKey;

@Entity(tableName = "payments")
public class PaymentEntity {

    @NonNull
    @PrimaryKey
    @ColumnInfo(name = "transaction_id")
    private String transactionId = "";

    @ColumnInfo(name = "payment_id")
    private String paymentId;

    @ColumnInfo(name = "amount")
    private int amount;

    @ColumnInfo(name = "subject")
    private String subject;

    @ColumnInfo(name = "status")
    private String status;

    @ColumnInfo(name = "payment_url")
    private String paymentUrl;

    @ColumnInfo(name = "created_at")
    private long createdAt;

    @ColumnInfo(name = "updated_at")
    private long updatedAt;

    @ColumnInfo(name = "user_id")
    private int userId;

    @ColumnInfo(name = "backend_mode")
    private boolean backendMode;

    @ColumnInfo(name = "product_id")
    private int productId;

    @ColumnInfo(name = "quantity")
    private int quantity;

    @ColumnInfo(name = "inventory_processed")
    private boolean inventoryProcessed;

    public PaymentEntity() {
    }

    @NonNull
    public String getTransactionId() { return transactionId; }
    public void setTransactionId(@NonNull String transactionId) {
        this.transactionId = transactionId;
    }

    public String getPaymentId() { return paymentId; }
    public void setPaymentId(String paymentId) { this.paymentId = paymentId; }

    public int getAmount() { return amount; }
    public void setAmount(int amount) { this.amount = amount; }

    public String getSubject() { return subject; }
    public void setSubject(String subject) { this.subject = subject; }

    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }

    public String getPaymentUrl() { return paymentUrl; }
    public void setPaymentUrl(String paymentUrl) { this.paymentUrl = paymentUrl; }

    public long getCreatedAt() { return createdAt; }
    public void setCreatedAt(long createdAt) { this.createdAt = createdAt; }

    public long getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(long updatedAt) { this.updatedAt = updatedAt; }

    public int getUserId() { return userId; }
    public void setUserId(int userId) { this.userId = userId; }

    public boolean isBackendMode() { return backendMode; }
    public void setBackendMode(boolean backendMode) { this.backendMode = backendMode; }

    public int getProductId() { return productId; }
    public void setProductId(int productId) { this.productId = productId; }

    public int getQuantity() { return quantity; }
    public void setQuantity(int quantity) { this.quantity = quantity; }

    public boolean isInventoryProcessed() { return inventoryProcessed; }
    public void setInventoryProcessed(boolean inventoryProcessed) {
        this.inventoryProcessed = inventoryProcessed;
    }
}
