package com.example.myapplication.data.payment;

import android.content.Context;

import androidx.room.Room;
import androidx.test.core.app.ApplicationProvider;

import com.example.myapplication.data.local.AppDatabase;
import com.example.myapplication.data.local.entity.ProductEntity;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class PaymentEventProcessorTest {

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
    public void duplicateConfirmedEventIsIgnored() {
        int productId = insertProduct("Cemento", "123", 10, 7);
        PaymentEvent event = confirmedEvent("pay-1",
                Collections.singletonList(new PaymentEventItem(productId, "", 3, 1250L)));

        assertTrue(PaymentEventProcessor.process(database, 7, event));
        assertFalse(PaymentEventProcessor.process(database, 7, event));
        assertEquals(7, database.productDao().getProductByIdSync(productId, 7).getStock());
        assertEquals(1, database.movementDao()
                .getAllMovementsSyncByUser(7).size());
    }

    @Test
    public void confirmedEventReturnsMovementsForPostCommitSync() {
        int productId = insertProduct("Cemento", "123", 10, 7);
        PaymentEvent event = confirmedEvent("pay-sync",
                Collections.singletonList(new PaymentEventItem(productId, "", 3, 1250L)));

        java.util.List<com.example.myapplication.data.local.entity.MovementEntity> movements =
                PaymentEventProcessor.processAndGetMovements(database, 7, event);

        assertEquals(1, movements.size());
        assertEquals(com.example.myapplication.data.local.entity.MovementEntity.TYPE_SALIDA,
                movements.get(0).getMovementType());
        assertEquals(7, movements.get(0).getStockAfter());
    }

    @Test
    public void failedEventIsNotReprocessedAfterStockChanges() {
        int productId = insertProduct("Cemento", "123", 1, 7);
        PaymentEvent event = confirmedEvent("pay-failed",
                Collections.singletonList(new PaymentEventItem(productId, "", 2, 1250L)));

        assertFalse(PaymentEventProcessor.process(database, 7, event));

        database.productDao().updateStock(
                productId,
                10,
                System.currentTimeMillis());

        assertFalse(PaymentEventProcessor.process(database, 7, event));
        assertEquals(10, database.productDao().getProductByIdSync(productId, 7).getStock());
        assertTrue(database.movementDao().getAllMovementsSyncByUser(7).isEmpty());
    }

    @Test
    public void insufficientStockRollsBackWholeEvent() {
        int productId = insertProduct("Cemento", "123", 2, 7);
        PaymentEvent event = confirmedEvent("pay-2",
                Collections.singletonList(new PaymentEventItem(productId, "", 3, 1250L)));

        assertFalse(PaymentEventProcessor.process(database, 7, event));
        assertEquals(2, database.productDao().getProductByIdSync(productId, 7).getStock());
        assertTrue(database.movementDao().getAllMovementsSyncByUser(7).isEmpty());
    }

    @Test
    public void nonConfirmedEventDoesNotChangeInventory() {
        int productId = insertProduct("Cemento", "123", 10, 7);
        PaymentEvent event = new PaymentEvent(
                "pay-3",
                PaymentEventStatus.PENDING,
                PaymentEventSource.LOCAL_MACHINE,
                1000L,
                Collections.singletonList(new PaymentEventItem(productId, "", 3, 1250L)));

        assertFalse(PaymentEventProcessor.process(database, 7, event));
        assertEquals(10, database.productDao().getProductByIdSync(productId, 7).getStock());
        assertTrue(database.movementDao().getAllMovementsSyncByUser(7).isEmpty());
    }

    @Test
    public void multiItemFailureRollsBackEveryMovement() {
        int firstId = insertProduct("Cemento", "123", 5, 7);
        int secondId = insertProduct("Arena", "456", 1, 7);
        PaymentEvent event = confirmedEvent("pay-4", Arrays.asList(
                new PaymentEventItem(firstId, "", 3, 1250L),
                new PaymentEventItem(secondId, "", 2, 800L)));

        assertFalse(PaymentEventProcessor.process(database, 7, event));
        assertEquals(5, database.productDao().getProductByIdSync(firstId, 7).getStock());
        assertEquals(1, database.productDao().getProductByIdSync(secondId, 7).getStock());
        assertTrue(database.movementDao().getAllMovementsSyncByUser(7).isEmpty());
    }

    private int insertProduct(String name, String barcode, int stock, int userId) {
        ProductEntity product = new ProductEntity();
        product.setName(name);
        product.setCategory("General");
        product.setLocation("");
        product.setPrice(0);
        product.setStock(stock);
        product.setBarcode(barcode);
        product.setUserId(userId);
        long id = database.productDao().insertProduct(product);
        return (int) id;
    }

    private PaymentEvent confirmedEvent(String externalId,
                                         java.util.List<PaymentEventItem> items) {
        return new PaymentEvent(
                externalId,
                PaymentEventStatus.CONFIRMED,
                PaymentEventSource.WEBHOOK_API,
                1000L,
                items);
    }
}
