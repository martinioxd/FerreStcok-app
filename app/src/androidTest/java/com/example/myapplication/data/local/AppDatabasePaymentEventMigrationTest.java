package com.example.myapplication.data.local;

import android.content.Context;

import androidx.sqlite.db.SupportSQLiteDatabase;
import androidx.sqlite.db.SupportSQLiteOpenHelper;
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory;
import androidx.test.core.app.ApplicationProvider;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class AppDatabasePaymentEventMigrationTest {

    @Test
    public void migration7To8CreatesIdempotencyTableAndPreservesInventory() {
        Context context = ApplicationProvider.getApplicationContext();
        SupportSQLiteOpenHelper.Configuration configuration =
                SupportSQLiteOpenHelper.Configuration.builder(context)
                        .name("migration-7-8-test")
                        .callback(new SupportSQLiteOpenHelper.Callback(7) {
                            @Override
                            public void onCreate(SupportSQLiteDatabase db) {
                                createVersion7Fixture(db);
                            }

                            @Override
                            public void onUpgrade(SupportSQLiteDatabase db, int oldVersion, int newVersion) {
                            }
                        })
                        .build();

        context.deleteDatabase("migration-7-8-test");
        SupportSQLiteOpenHelper helper = new FrameworkSQLiteOpenHelperFactory().create(configuration);
        SupportSQLiteDatabase db = helper.getWritableDatabase();
        AppDatabase.MIGRATION_7_8.migrate(db);

        android.database.Cursor product = db.query(
                "SELECT name, stock, user_id FROM products WHERE id = 1");
        assertTrue(product.moveToFirst());
        assertEquals("Cemento", product.getString(0));
        assertEquals(20, product.getInt(1));
        assertEquals(7, product.getInt(2));
        product.close();

        android.database.Cursor movement = db.query(
                "SELECT product_name, quantity FROM movements WHERE id = 1");
        assertTrue(movement.moveToFirst());
        assertEquals("Cemento", movement.getString(0));
        assertEquals(5, movement.getInt(1));
        movement.close();

        db.execSQL("INSERT OR IGNORE INTO processed_payment_events "
                + "(external_payment_id, source, status, received_at, processed_at, error_message) "
                + "VALUES ('pay-1', 'WEBHOOK_API', 'CONFIRMED', 1000, 1001, NULL)");
        db.execSQL("INSERT OR IGNORE INTO processed_payment_events "
                + "(external_payment_id, source, status, received_at, processed_at, error_message) "
                + "VALUES ('pay-1', 'WEBHOOK_API', 'CONFIRMED', 1000, 1002, NULL)");

        android.database.Cursor processed = db.query(
                "SELECT COUNT(*) FROM processed_payment_events "
                        + "WHERE external_payment_id = 'pay-1'");
        assertTrue(processed.moveToFirst());
        assertEquals(1, processed.getInt(0));
        processed.close();
        helper.close();
        context.deleteDatabase("migration-7-8-test");
    }

    private void createVersion7Fixture(SupportSQLiteDatabase db) {
        db.execSQL("CREATE TABLE products ("
                + "id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,"
                + "remote_id TEXT, name TEXT, category TEXT, location TEXT, price REAL,"
                + "stock INTEGER NOT NULL, is_bulk INTEGER NOT NULL, barcode TEXT,"
                + "image_url TEXT, created_at INTEGER NOT NULL, updated_at INTEGER NOT NULL,"
                + "user_id INTEGER NOT NULL)");
        db.execSQL("CREATE TABLE movements ("
                + "id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,"
                + "product_id INTEGER NOT NULL, product_name TEXT, movement_type TEXT,"
                + "quantity INTEGER NOT NULL, stock_before INTEGER NOT NULL,"
                + "stock_after INTEGER NOT NULL, user TEXT, notes TEXT, timestamp INTEGER NOT NULL,"
                + "user_id INTEGER NOT NULL, remote_id TEXT, is_cancelled INTEGER NOT NULL,"
                + "cancel_reason TEXT, cancelled_at INTEGER NOT NULL)");
        db.execSQL("INSERT INTO products "
                + "(id, remote_id, name, category, location, price, stock, is_bulk, barcode,"
                + "image_url, created_at, updated_at, user_id)"
                + " VALUES (1, 'remote-1', 'Cemento', 'Construcción', 'A1', 12.5,"
                + " 20, 0, '123', NULL, 1, 2, 7)");
        db.execSQL("INSERT INTO movements "
                + "(id, product_id, product_name, movement_type, quantity, stock_before,"
                + " stock_after, user, notes, timestamp, user_id, remote_id,"
                + " is_cancelled, cancel_reason, cancelled_at)"
                + " VALUES (1, 1, 'Cemento', 'ENTRADA', 5, 15, 20, 'Operador', '',"
                + " 1000, 7, NULL, 0, NULL, 0)");
    }
}
