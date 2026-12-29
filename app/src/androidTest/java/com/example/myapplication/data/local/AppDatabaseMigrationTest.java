package com.example.myapplication.data.local;

import android.content.Context;

import androidx.sqlite.db.SupportSQLiteDatabase;
import androidx.sqlite.db.SupportSQLiteOpenHelper;
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory;
import androidx.test.core.app.ApplicationProvider;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class AppDatabaseMigrationTest {
    @Test
    public void migration6To7PreservesInventoryAndDropsPayments() {
        Context context = ApplicationProvider.getApplicationContext();
        SupportSQLiteOpenHelper.Configuration configuration =
                SupportSQLiteOpenHelper.Configuration.builder(context)
                        .name("migration-6-7-test")
                        .callback(new SupportSQLiteOpenHelper.Callback(6) {
                            @Override
                            public void onCreate(SupportSQLiteDatabase db) {
                                createVersion6Fixture(db);
                            }

                            @Override
                            public void onUpgrade(SupportSQLiteDatabase db, int oldVersion, int newVersion) {
                            }
                        })
                        .build();

        context.deleteDatabase("migration-6-7-test");
        SupportSQLiteOpenHelper helper = new FrameworkSQLiteOpenHelperFactory().create(configuration);
        SupportSQLiteDatabase db = helper.getWritableDatabase();
        AppDatabase.MIGRATION_6_7.migrate(db);

        android.database.Cursor product = db.query(
                "SELECT name, stock, user_id FROM products WHERE id = 1");
        assertTrue(product.moveToFirst());
        assertEquals("Cemento", product.getString(0));
        assertEquals(12, product.getInt(1));
        assertEquals(7, product.getInt(2));
        product.close();

        android.database.Cursor movement = db.query(
                "SELECT product_name, quantity, stock_before, stock_after, user_id FROM movements WHERE id = 1");
        assertTrue(movement.moveToFirst());
        assertEquals("Cemento", movement.getString(0));
        assertEquals(2, movement.getInt(1));
        assertEquals(14, movement.getInt(2));
        assertEquals(12, movement.getInt(3));
        assertEquals(7, movement.getInt(4));
        movement.close();

        android.database.Cursor payments = db.query(
                "SELECT name FROM sqlite_master WHERE type='table' AND name='payments'");
        assertFalse(payments.moveToFirst());
        payments.close();
        helper.close();
        context.deleteDatabase("migration-6-7-test");
    }

    private void createVersion6Fixture(SupportSQLiteDatabase db) {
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
        db.execSQL("CREATE TABLE payments ("
                + "transaction_id TEXT PRIMARY KEY NOT NULL, status TEXT)");
        db.execSQL("INSERT INTO products "
                + "(id, remote_id, name, category, location, price, stock, is_bulk, barcode,"
                + "image_url, created_at, updated_at, user_id)"
                + " VALUES (1, 'remote-1', 'Cemento', 'Construcción', 'A1', 12.5,"
                + " 12, 0, '123', NULL, 1, 2, 7)");
        db.execSQL("INSERT INTO movements "
                + "(id, product_id, product_name, movement_type, quantity, stock_before,"
                + " stock_after, user, notes, timestamp, user_id, remote_id,"
                + " is_cancelled, cancel_reason, cancelled_at)"
                + " VALUES (1, 1, 'Cemento', 'SALIDA', 2, 14, 12, 'Operador', '',"
                + " 1000, 7, NULL, 0, NULL, 0)");
        db.execSQL("INSERT INTO payments (transaction_id, status) VALUES ('pay-1', 'PAGADO')");
    }
}
