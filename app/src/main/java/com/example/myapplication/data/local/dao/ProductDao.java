package com.example.myapplication.data.local.dao;

import androidx.lifecycle.LiveData;
import androidx.room.Dao;
import androidx.room.Delete;
import androidx.room.Insert;
import androidx.room.OnConflictStrategy;
import androidx.room.Query;
import androidx.room.Update;

import com.example.myapplication.data.local.entity.ProductEntity;

import java.util.List;

@Dao
public interface ProductDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    long insertProduct(ProductEntity product);

    @Update
    void updateProduct(ProductEntity product);

    @Delete
    void deleteProduct(ProductEntity product);

    @Query("DELETE FROM products WHERE id = :productId")
    void deleteProductById(int productId);

    @Query("SELECT * FROM products WHERE user_id = :userId ORDER BY name ASC")
    LiveData<List<ProductEntity>> getAllProducts(int userId);

    @Query("SELECT * FROM products ORDER BY name ASC")
    List<ProductEntity> getAllProductsSync();

    @Query("SELECT * FROM products WHERE user_id = :userId ORDER BY name ASC")
    List<ProductEntity> getAllProductsSyncByUser(int userId);

    @Query("SELECT * FROM products WHERE id = :productId LIMIT 1")
    LiveData<ProductEntity> getProductById(int productId);

    @Query("SELECT * FROM products WHERE id = :productId LIMIT 1")
    ProductEntity getProductByIdSync(int productId);

    @Query("SELECT * FROM products WHERE id = :productId AND user_id = :userId LIMIT 1")
    ProductEntity getProductByIdSync(int productId, int userId);

    @Query("SELECT * FROM products WHERE user_id = :userId AND (" +
           "name LIKE '%' || :query || '%' OR " +
           "category LIKE '%' || :query || '%') " +
           "ORDER BY name ASC")
    LiveData<List<ProductEntity>> searchProducts(String query, int userId);

    @Query("SELECT * FROM products WHERE user_id = :userId AND stock < :threshold ORDER BY stock ASC")
    LiveData<List<ProductEntity>> getLowStockProducts(int threshold, int userId);

    @Query("SELECT * FROM products WHERE barcode = :barcode LIMIT 1")
    ProductEntity getProductByBarcodeSync(String barcode);

    @Query("SELECT * FROM products WHERE barcode = :barcode AND user_id = :userId LIMIT 1")
    ProductEntity getProductByBarcodeSync(String barcode, int userId);

    @Query("SELECT * FROM products WHERE barcode = :barcode AND user_id = :userId LIMIT 1")
    LiveData<ProductEntity> observeProductByBarcodeForUser(String barcode, int userId);

    @Query("SELECT * FROM products WHERE remote_id = :remoteId LIMIT 1")
    ProductEntity getProductByRemoteIdSync(String remoteId);

    @Query("UPDATE products SET stock = :newStock, updated_at = :updatedAt WHERE id = :productId")
    void updateStock(int productId, int newStock, long updatedAt);

    @Query("UPDATE products SET stock = :newStock, updated_at = :updatedAt " +
           "WHERE id = :productId AND user_id = :userId AND stock = :expectedStock")
    int updateStockIfMatches(int productId, int userId, int expectedStock,
                             int newStock, long updatedAt);

    @Query("UPDATE products SET stock = :newStock, updated_at = :updatedAt WHERE stock = :oldStock")
    int updateStockWhereEquals(int oldStock, int newStock, long updatedAt);

    @Query("SELECT COUNT(*) FROM products WHERE user_id = :userId")
    int getProductCount(int userId);

    @Query("SELECT COUNT(*) FROM products WHERE user_id = :userId")
    LiveData<Integer> observeProductCount(int userId);
}
