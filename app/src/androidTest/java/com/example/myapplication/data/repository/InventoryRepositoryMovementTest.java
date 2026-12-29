package com.example.myapplication.data.repository;

import android.content.Context;

import androidx.room.Room;
import androidx.test.core.app.ApplicationProvider;

import com.example.myapplication.data.local.AppDatabase;
import com.example.myapplication.data.local.entity.MovementEntity;
import com.example.myapplication.data.local.entity.ProductEntity;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

public class InventoryRepositoryMovementTest {
    private AppDatabase database;

    @Before
    public void setUp() {
        Context context = ApplicationProvider.getApplicationContext();
        database = Room.inMemoryDatabaseBuilder(context, AppDatabase.class).build();
    }

    @After
    public void tearDown() {
        database.close();
    }

    @Test
    public void recordsOutputAndStockChangeTogether() {
        ProductEntity product = insertProduct(8, 7);

        MovementEntity movement = InventoryRepository.applyMovementAtomically(
                database, 7, product.getId(), 3, MovementEntity.TYPE_SALIDA,
                "Operador", "Salida", 1000L);

        assertEquals(5, database.productDao().getProductByIdSync(product.getId(), 7).getStock());
        assertEquals(8, movement.getStockBefore());
        assertEquals(5, movement.getStockAfter());
        assertEquals(1, database.movementDao().getAllMovementsSyncByUser(7).size());
    }

    @Test
    public void rejectsInsufficientStockWithoutMutation() {
        ProductEntity product = insertProduct(2, 7);

        assertThrows(IllegalArgumentException.class, () -> InventoryRepository.applyMovementAtomically(
                database, 7, product.getId(), 3, MovementEntity.TYPE_MERMA,
                "Operador", "Merma", 1001L));

        assertEquals(2, database.productDao().getProductByIdSync(product.getId(), 7).getStock());
        assertTrue(database.movementDao().getAllMovementsSyncByUser(7).isEmpty());
    }

    @Test
    public void rejectsNonPositiveQuantityWithoutMutation() {
        ProductEntity product = insertProduct(2, 7);

        assertThrows(IllegalArgumentException.class, () -> InventoryRepository.applyMovementAtomically(
                database, 7, product.getId(), 0, MovementEntity.TYPE_ENTRADA,
                "Operador", "Entrada", 1002L));

        assertEquals(2, database.productDao().getProductByIdSync(product.getId(), 7).getStock());
        assertTrue(database.movementDao().getAllMovementsSyncByUser(7).isEmpty());
    }

    @Test
    public void rejectsEntryOverflowWithoutMutation() {
        ProductEntity product = insertProduct(Integer.MAX_VALUE, 7);

        assertThrows(IllegalArgumentException.class, () -> InventoryRepository.applyMovementAtomically(
                database, 7, product.getId(), 1, MovementEntity.TYPE_ENTRADA,
                "Operador", "Entrada", 1003L));

        assertEquals(Integer.MAX_VALUE,
                database.productDao().getProductByIdSync(product.getId(), 7).getStock());
        assertTrue(database.movementDao().getAllMovementsSyncByUser(7).isEmpty());
    }

    @Test
    public void movementInsertFailureRollsBackStock() {
        ProductEntity product = insertProduct(8, 7);
        database.getOpenHelper().getWritableDatabase().execSQL(
                "CREATE TRIGGER fail_movement_insert BEFORE INSERT ON movements "
                        + "BEGIN SELECT RAISE(ABORT, 'forced movement failure'); END;");

        assertThrows(RuntimeException.class, () -> InventoryRepository.applyMovementAtomically(
                database, 7, product.getId(), 3, MovementEntity.TYPE_SALIDA,
                "Operador", "Salida", 1004L));

        assertEquals(8, database.productDao().getProductByIdSync(product.getId(), 7).getStock());
        assertTrue(database.movementDao().getAllMovementsSyncByUser(7).isEmpty());
    }

    @Test
    public void cancellingOutputRestoresQuantityToCurrentStock() {
        ProductEntity product = insertProduct(10, 7);
        MovementEntity movement = InventoryRepository.applyMovementAtomically(
                database, 7, product.getId(), 3, MovementEntity.TYPE_SALIDA,
                "Operador", "Salida", 1005L);
        database.productDao().updateStock(product.getId(), 12, 1006L);

        InventoryRepository.cancelOutputMovementAtomically(
                database, 7, movement.getId(), "Pedido cancelado", 1007L);

        assertEquals(15, database.productDao()
                .getProductByIdSync(product.getId(), 7).getStock());
        assertTrue(database.movementDao()
                .getMovementByIdSync(movement.getId(), 7).isCancelled());
    }

    private ProductEntity insertProduct(int stock, int userId) {
        ProductEntity product = new ProductEntity();
        product.setName("Producto");
        product.setStock(stock);
        product.setUserId(userId);
        long id = database.productDao().insertProduct(product);
        product.setId((int) id);
        return product;
    }
}
