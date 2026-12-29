package com.example.myapplication.data.local;

import android.content.Context;

import androidx.room.Database;
import androidx.room.Room;
import androidx.room.RoomDatabase;
import androidx.room.migration.Migration;
import androidx.sqlite.db.SupportSQLiteDatabase;

import com.example.myapplication.data.local.dao.MovementDao;
import com.example.myapplication.data.local.dao.ProductDao;
import com.example.myapplication.data.local.dao.ProcessedPaymentEventDao;
import com.example.myapplication.data.local.dao.UserDao;
import com.example.myapplication.data.local.entity.MovementEntity;
import com.example.myapplication.data.local.entity.ProcessedPaymentEventEntity;
import com.example.myapplication.data.local.entity.ProductEntity;
import com.example.myapplication.data.local.entity.UserEntity;

@Database(
    entities = {
        ProductEntity.class,
        MovementEntity.class,
        UserEntity.class,
        ProcessedPaymentEventEntity.class
    },
    version = 8,
    exportSchema = false
)
public abstract class AppDatabase extends RoomDatabase {

    private static final String DATABASE_NAME = "inventory_db";

    private static volatile AppDatabase instance;

    public abstract ProductDao productDao();
    public abstract MovementDao movementDao();
    public abstract UserDao userDao();
    public abstract ProcessedPaymentEventDao processedPaymentEventDao();

    static final Migration MIGRATION_1_2 = new Migration(1, 2) {
        @Override
        public void migrate(SupportSQLiteDatabase database) {
            // Crear tabla de usuarios
            database.execSQL(
                "CREATE TABLE IF NOT EXISTS `users` (" +
                "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                "`username` TEXT, " +
                "`password_hash` TEXT, " +
                "`display_name` TEXT, " +
                "`created_at` INTEGER NOT NULL DEFAULT 0)"
            );
            database.execSQL(
                "CREATE UNIQUE INDEX IF NOT EXISTS `index_users_username` ON `users` (`username`)"
            );
            // Agregar columna user_id a products
            database.execSQL("ALTER TABLE products ADD COLUMN user_id INTEGER NOT NULL DEFAULT 0");
            // Agregar columna user_id a movements
            database.execSQL("ALTER TABLE movements ADD COLUMN user_id INTEGER NOT NULL DEFAULT 0");
        }
    };

    static final Migration MIGRATION_2_3 = new Migration(2, 3) {
        @Override
        public void migrate(SupportSQLiteDatabase database) {
            database.execSQL(
                    "CREATE TABLE IF NOT EXISTS `payments` (" +
                    "`transaction_id` TEXT NOT NULL, " +
                    "`payment_id` TEXT, " +
                    "`amount` INTEGER NOT NULL, " +
                    "`subject` TEXT, " +
                    "`status` TEXT, " +
                    "`payment_url` TEXT, " +
                    "`created_at` INTEGER NOT NULL, " +
                    "`updated_at` INTEGER NOT NULL, " +
                    "`user_id` INTEGER NOT NULL, " +
                    "`backend_mode` INTEGER NOT NULL DEFAULT 0, " +
                    "PRIMARY KEY(`transaction_id`))"
            );
        }
    };

    static final Migration MIGRATION_3_4 = new Migration(3, 4) {
        @Override
        public void migrate(SupportSQLiteDatabase database) {
            database.execSQL(
                    "ALTER TABLE payments ADD COLUMN product_id INTEGER NOT NULL DEFAULT 0"
            );
            database.execSQL(
                    "ALTER TABLE payments ADD COLUMN quantity INTEGER NOT NULL DEFAULT 0"
            );
            database.execSQL(
                    "ALTER TABLE payments ADD COLUMN inventory_processed INTEGER NOT NULL DEFAULT 0"
            );
        }
    };

    static final Migration MIGRATION_4_5 = new Migration(4, 5) {
        @Override
        public void migrate(SupportSQLiteDatabase database) {
            database.execSQL(
                    "UPDATE payments SET status = 'EN_PROCESO' " +
                    "WHERE status = 'PENDING' AND payment_id IS NOT NULL AND payment_id != ''"
            );
            database.execSQL(
                    "UPDATE payments SET status = 'PENDIENTE_SYNC' " +
                    "WHERE status = 'PENDING' AND (payment_id IS NULL OR payment_id = '')"
            );
            database.execSQL("UPDATE payments SET status = 'PAGADO' WHERE status = 'DONE'");
            database.execSQL("UPDATE payments SET status = 'RECHAZADO' WHERE status = 'REJECTED'");
        }
    };

    static final Migration MIGRATION_5_6 = new Migration(5, 6) {
        @Override
        public void migrate(SupportSQLiteDatabase database) {
            database.execSQL(
                    "ALTER TABLE movements ADD COLUMN is_cancelled INTEGER NOT NULL DEFAULT 0"
            );
            database.execSQL(
                    "ALTER TABLE movements ADD COLUMN remote_id TEXT"
            );
            database.execSQL(
                    "ALTER TABLE movements ADD COLUMN cancel_reason TEXT"
            );
            database.execSQL(
                    "ALTER TABLE movements ADD COLUMN cancelled_at INTEGER NOT NULL DEFAULT 0"
            );
        }
    };

    public static final Migration MIGRATION_6_7 = new Migration(6, 7) {
        @Override
        public void migrate(SupportSQLiteDatabase database) {
            database.execSQL("DROP TABLE IF EXISTS `payments`");
        }
    };

    public static final Migration MIGRATION_7_8 = new Migration(7, 8) {
        @Override
        public void migrate(SupportSQLiteDatabase database) {
            database.execSQL(
                "CREATE TABLE IF NOT EXISTS `processed_payment_events` (" +
                "`external_payment_id` TEXT NOT NULL, " +
                "`source` TEXT, " +
                "`status` TEXT, " +
                "`received_at` INTEGER NOT NULL, " +
                "`processed_at` INTEGER NOT NULL, " +
                "`error_message` TEXT, " +
                "PRIMARY KEY(`external_payment_id`))"
            );
        }
    };

    public static AppDatabase getInstance(Context context) {
        if (instance == null) {
            synchronized (AppDatabase.class) {
                if (instance == null) {
                    instance = Room.databaseBuilder(
                            context.getApplicationContext(),
                            AppDatabase.class,
                            DATABASE_NAME
                        )
                        .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4,
                                MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7,
                                MIGRATION_7_8)
                        .build();
                }
            }
        }
        return instance;
    }
}
