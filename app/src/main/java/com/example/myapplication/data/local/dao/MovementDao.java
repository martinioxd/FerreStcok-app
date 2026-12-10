package com.example.myapplication.data.local.dao;

import androidx.lifecycle.LiveData;
import androidx.room.Dao;
import androidx.room.Delete;
import androidx.room.Insert;
import androidx.room.OnConflictStrategy;
import androidx.room.Query;

import com.example.myapplication.data.local.entity.MovementEntity;
import com.example.myapplication.data.local.entity.SaleMovementRow;

import java.util.List;

@Dao
public interface MovementDao {

    @Insert(onConflict = OnConflictStrategy.ABORT)
    long insertMovement(MovementEntity movement);

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    long insertMovementIgnore(MovementEntity movement);

    @Query("SELECT * FROM movements WHERE user_id = :userId AND is_cancelled = 0 ORDER BY timestamp DESC")
    LiveData<List<MovementEntity>> getAllMovements(int userId);

    @Query("SELECT * FROM movements WHERE user_id = :userId AND is_cancelled = 0 ORDER BY timestamp DESC")
    List<MovementEntity> getAllMovementsSyncByUser(int userId);

    @Query("SELECT * FROM movements WHERE product_id = :productId AND user_id = :userId AND is_cancelled = 0 ORDER BY timestamp DESC")
    LiveData<List<MovementEntity>> getMovementsByProduct(int productId, int userId);

    @Query("SELECT * FROM movements WHERE movement_type = :type AND user_id = :userId AND is_cancelled = 0 ORDER BY timestamp DESC")
    LiveData<List<MovementEntity>> getMovementsByType(String type, int userId);

    @Query("SELECT * FROM movements WHERE timestamp BETWEEN :startTimestamp AND :endTimestamp AND user_id = :userId AND is_cancelled = 0 ORDER BY timestamp DESC")
    LiveData<List<MovementEntity>> getMovementsByDateRange(long startTimestamp, long endTimestamp, int userId);

    @Query("SELECT m.id AS movementId, m.timestamp AS timestamp, m.product_name AS productName, " +
            "m.quantity AS quantity, p.price AS unitPrice " +
            "FROM movements m INNER JOIN products p ON p.id = m.product_id " +
            "WHERE m.movement_type = 'SALIDA' AND m.user_id = :userId AND p.user_id = :userId " +
            "AND m.is_cancelled = 0 " +
            "AND m.timestamp BETWEEN :startTimestamp AND :endTimestamp ORDER BY m.timestamp DESC")
    List<SaleMovementRow> getSaleMovements(long startTimestamp, long endTimestamp, int userId);

    @Query("SELECT * FROM movements WHERE is_cancelled = 0 ORDER BY timestamp DESC LIMIT :limit")
    LiveData<List<MovementEntity>> getRecentMovements(int limit);

    @Query("SELECT COUNT(*) FROM movements WHERE movement_type = 'MERMA'")
    int getMermaCount();

    @Query("SELECT COUNT(*) FROM movements WHERE user_id = :userId AND is_cancelled = 0")
    LiveData<Integer> observeMovementCount(int userId);

    @Query("SELECT COUNT(*) FROM movements WHERE movement_type = :type " +
            "AND user_id = :userId AND is_cancelled = 0")
    LiveData<Integer> observeMovementCountByType(String type, int userId);

    @Query("SELECT * FROM movements WHERE id = :movementId AND user_id = :userId LIMIT 1")
    MovementEntity getMovementByIdSync(int movementId, int userId);

    @Query("UPDATE movements SET is_cancelled = 1, cancel_reason = :reason, " +
            "cancelled_at = :cancelledAt WHERE id = :movementId AND user_id = :userId " +
            "AND movement_type = 'SALIDA' AND is_cancelled = 0")
    int markOutputCancelled(int movementId, int userId, String reason, long cancelledAt);

    @Query("UPDATE movements SET is_cancelled = :cancelled, cancel_reason = :reason, " +
            "cancelled_at = :cancelledAt WHERE id = :movementId AND user_id = :userId")
    int updateCancellationFromCloud(int movementId, int userId, boolean cancelled,
                                    String reason, long cancelledAt);

    @Query("UPDATE movements SET remote_id = :remoteId WHERE id = :movementId")
    void updateRemoteId(int movementId, String remoteId);

    @Query("SELECT * FROM movements WHERE user_id = :userId AND timestamp = :timestamp " +
            "AND product_name = :productName AND movement_type = :movementType " +
            "AND quantity = :quantity ORDER BY id DESC LIMIT 1")
    MovementEntity getMovementByFingerprint(int userId, long timestamp, String productName,
                                            String movementType, int quantity);

    @Query("DELETE FROM movements WHERE is_cancelled = 1")
    int deleteAllCancelledMovements();

    @Query("DELETE FROM movements WHERE id = :movementId AND user_id = :userId")
    int deleteMovementById(int movementId, int userId);

    @Query("DELETE FROM movements WHERE product_id = :productId")
    void deleteMovementsForProduct(int productId);

    @Query("SELECT COUNT(*) FROM movements WHERE user_id = :userId AND timestamp = :timestamp AND product_name = :productName AND movement_type = :movementType AND quantity = :quantity")
    int existsMovement(int userId, long timestamp, String productName, String movementType, int quantity);
}
