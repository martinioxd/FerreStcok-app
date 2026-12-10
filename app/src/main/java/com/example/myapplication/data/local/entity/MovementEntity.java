package com.example.myapplication.data.local.entity;

import androidx.room.ColumnInfo;
import androidx.room.Entity;
import androidx.room.ForeignKey;
import androidx.room.Index;
import androidx.room.PrimaryKey;

@Entity(
    tableName = "movements",
    foreignKeys = @ForeignKey(
        entity = ProductEntity.class,
        parentColumns = "id",
        childColumns = "product_id",
        onDelete = ForeignKey.CASCADE
    ),
    indices = {@Index(value = "product_id")}
)
public class MovementEntity {

    public static final String TYPE_ENTRADA = "ENTRADA";
    public static final String TYPE_SALIDA  = "SALIDA";
    public static final String TYPE_MERMA   = "MERMA";

    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "id")
    private int id;

    @ColumnInfo(name = "product_id")
    private int productId;

    @ColumnInfo(name = "product_name")
    private String productName;

    @ColumnInfo(name = "movement_type")
    private String movementType;

    @ColumnInfo(name = "quantity")
    private int quantity;

    @ColumnInfo(name = "stock_before")
    private int stockBefore;

    @ColumnInfo(name = "stock_after")
    private int stockAfter;

    @ColumnInfo(name = "user")
    private String user;

    @ColumnInfo(name = "notes")
    private String notes;

    @ColumnInfo(name = "timestamp")
    private long timestamp;

    @ColumnInfo(name = "user_id")
    private int userId;

    @ColumnInfo(name = "remote_id")
    private String remoteId;

    @ColumnInfo(name = "is_cancelled", defaultValue = "0")
    private boolean cancelled;

    @ColumnInfo(name = "cancel_reason")
    private String cancelReason;

    @ColumnInfo(name = "cancelled_at", defaultValue = "0")
    private long cancelledAt;

    public MovementEntity() {
        this.timestamp = System.currentTimeMillis();
    }

    public int getId() { return id; }
    public void setId(int id) { this.id = id; }

    public int getProductId() { return productId; }
    public void setProductId(int productId) { this.productId = productId; }

    public String getProductName() { return productName; }
    public void setProductName(String productName) { this.productName = productName; }

    public String getMovementType() { return movementType; }
    public void setMovementType(String movementType) { this.movementType = movementType; }

    public int getQuantity() { return quantity; }
    public void setQuantity(int quantity) { this.quantity = quantity; }

    public int getStockBefore() { return stockBefore; }
    public void setStockBefore(int stockBefore) { this.stockBefore = stockBefore; }

    public int getStockAfter() { return stockAfter; }
    public void setStockAfter(int stockAfter) { this.stockAfter = stockAfter; }

    public String getUser() { return user; }
    public void setUser(String user) { this.user = user; }

    public String getNotes() { return notes; }
    public void setNotes(String notes) { this.notes = notes; }

    public long getTimestamp() { return timestamp; }
    public void setTimestamp(long timestamp) { this.timestamp = timestamp; }

    public int getUserId() { return userId; }
    public void setUserId(int userId) { this.userId = userId; }

    public String getRemoteId() { return remoteId; }
    public void setRemoteId(String remoteId) { this.remoteId = remoteId; }

    public boolean isCancelled() { return cancelled; }
    public void setCancelled(boolean cancelled) { this.cancelled = cancelled; }

    public String getCancelReason() { return cancelReason; }
    public void setCancelReason(String cancelReason) { this.cancelReason = cancelReason; }

    public long getCancelledAt() { return cancelledAt; }
    public void setCancelledAt(long cancelledAt) { this.cancelledAt = cancelledAt; }

    public boolean isIncrement() {
        return TYPE_ENTRADA.equals(this.movementType);
    }
}
