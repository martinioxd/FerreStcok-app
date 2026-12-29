# Inventory-Only App Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Remove Khipu, sales/payment reporting, and the payment backend while keeping FerreStock’s manual inventory workflows and existing inventory data safe.

**Architecture:** Keep Room as the local source of truth for products and movements, and keep the existing Firebase inventory sync. Commit each movement and stock update atomically in Room; remove payment persistence with a Room 6→7 migration that drops only the payments table.

**Tech Stack:** Java, AndroidX Room, Android instrumentation tests, Gradle, Firebase Realtime Database, Node.js payment backend (removed).

**Spec:** `docs/superpowers/specs/2026-12-29-inventory-only-design.md`

## Global Constraints

- Keep manual product, incoming, outgoing, waste, and movement-history workflows.
- Remove Khipu/payment UI, payment-only Android code, financial sales reports, Render/backend settings, and the payment-only Node backend.
- Preserve existing products and movements; migrate Room 6→7 by dropping only `payments`.
- Do not use a destructive Room migration fallback.
- Commit each Room inventory movement and stock update together; sync Firebase only after the Room commit.
- Retain Firebase inventory synchronization and local Firebase configuration requirements.
- Do not include API secrets or a backend URL in Android source/configuration.

## Review Focus

- An output/waste movement above current stock must fail without changing stock or adding a movement. Test: `rejectsInsufficientStockWithoutMutation`.
- A movement insert failure must roll back its stock update. Test: `movementInsertFailureRollsBackStock`.
- A valid movement must persist both the expected stock and movement record. Test: `recordsOutputAndStockChangeTogether`.
- Updating an existing Room v6 database must retain products/movements and remove payments only. Test: `migration6To7PreservesInventoryAndDropsPayments`.
- Old payment deep links must no longer open the output activity. Test: `paymentDeepLinksDoNotResolveToFerreStock`.

---

### Task 1: Remove Android payment features and protect inventory writes

**Files:**
- Modify: `app/build.gradle`
- Modify: `app/src/main/AndroidManifest.xml`
- Modify: `app/src/main/java/com/example/myapplication/MainActivity.java`
- Modify: `app/src/main/java/com/example/myapplication/config/AppPreferencesManager.java`
- Modify: `app/src/main/java/com/example/myapplication/data/local/AppDatabase.java`
- Modify: `app/src/main/java/com/example/myapplication/data/local/dao/MovementDao.java`
- Modify: `app/src/main/java/com/example/myapplication/data/local/dao/ProductDao.java`
- Modify: `app/src/main/java/com/example/myapplication/data/repository/InventoryRepository.java`
- Modify: `app/src/main/java/com/example/myapplication/ui/history/HistoryActivity.java`
- Modify: `app/src/main/java/com/example/myapplication/ui/home/HomeActivity.java`
- Modify: `app/src/main/java/com/example/myapplication/ui/salida/SalidaNuevaActivity.java`
- Modify: `app/src/main/res/layout/activity_home.xml`
- Modify: `app/src/main/res/layout/activity_salida_nueva.xml`
- Modify: `app/src/main/res/layout/sheet_app_settings.xml`
- Delete: `app/src/main/java/com/example/myapplication/config/AppConfigManager.java`
- Delete: `app/src/main/java/com/example/myapplication/data/local/dao/PaymentDao.java`
- Delete: `app/src/main/java/com/example/myapplication/data/local/entity/PaymentEntity.java`
- Delete: `app/src/main/java/com/example/myapplication/data/local/entity/SaleMovementRow.java`
- Delete: `app/src/main/java/com/example/myapplication/network/KhipuV3Service.java`
- Delete: `app/src/main/java/com/example/myapplication/network/PaymentRepository.java`
- Delete: `app/src/main/java/com/example/myapplication/network/RetrofitClient.java` (payment-only client; retain `data/remote/RetrofitClient.java` for Open Food Facts)
- Delete: `app/src/main/java/com/example/myapplication/network/api/ApiService.java`
- Delete: `app/src/main/java/com/example/myapplication/network/model/CreatePaymentRequest.java`
- Delete: `app/src/main/java/com/example/myapplication/network/model/CreatePaymentResponse.java`
- Delete: `app/src/main/java/com/example/myapplication/network/model/FinancialReportResponse.java`
- Delete: `app/src/main/java/com/example/myapplication/network/model/HealthResponse.java`
- Delete: `app/src/main/java/com/example/myapplication/network/model/PaymentStatusResponse.java`
- Delete: `app/src/main/java/com/example/myapplication/reporting/PdfReportManager.java`
- Delete: `app/src/main/res/layout/layout_demo_banner.xml`
- Test: `app/src/androidTest/java/com/example/myapplication/data/repository/InventoryRepositoryMovementTest.java`
- Test: `app/src/androidTest/java/com/example/myapplication/data/local/AppDatabaseMigrationTest.java`
- Test: `app/src/androidTest/java/com/example/myapplication/PaymentDeepLinkRemovalTest.java`

**Interfaces:**
- Set `AppDatabase` version to `7`; add `MIGRATION_6_7` executing `DROP TABLE IF EXISTS payments`. Keep migrations 1→2 through 5→6 and remove `fallbackToDestructiveMigration()`.
- Add `ProductDao.getProductByIdSync(int productId, int userId)` and `ProductDao.updateStockIfMatches(int productId, int userId, int expectedStock, int newStock, long updatedAt)`, returning the affected-row count.
- Produce package-private static `MovementEntity applyMovementAtomically(AppDatabase database, int userId, int productId, int quantity, String movementType, String user, String notes, long timestamp)`. It throws `IllegalArgumentException` for missing/wrong-user products, nonpositive quantities, insufficient stock, unsupported movement types, or stock overflow.
- `registerMovement()` calls the atomic method on its database executor, then syncs the saved movement to Firebase only after it returns successfully.
- Preserve the existing stored shortcut value for the home movement-history card, while naming it for inventory movements in code and UI.
- Make the output activity non-exported and remove its payment URI filters.
- Keep `MainActivity`’s existing inventory migration work; remove its payment/report/export behavior.

- [ ] **Step 1: Write regression tests before changing Android behavior**

Add these cases:
- In `InventoryRepositoryMovementTest`, use an in-memory `AppDatabase`:
  - `recordsOutputAndStockChangeTogether`: stock 8, salida quantity 3 → stock 5 and a movement with `stockBefore=8`, `stockAfter=5`.
  - `rejectsInsufficientStockWithoutMutation`: stock 2, merma quantity 3 → error, stock remains 2, no movement.
  - `rejectsNonPositiveQuantityWithoutMutation`: zero quantity → error and no writes.
  - `rejectsEntryOverflowWithoutMutation`: stock `Integer.MAX_VALUE`, entrada quantity 1 → error and unchanged stock.
  - `movementInsertFailureRollsBackStock`: install a SQLite trigger that aborts movement inserts; stock remains unchanged.
- In `AppDatabaseMigrationTest`, add `migration6To7PreservesInventoryAndDropsPayments`: create a version-6 `SupportSQLiteDatabase` fixture with product/movement/payment rows; run `MIGRATION_6_7`; assert product/movement values remain and `payments` no longer exists.
- In `PaymentDeepLinkRemovalTest`, add `paymentDeepLinksDoNotResolveToFerreStock`: query the package manager for `ferrestock://pago-exitoso` and `ferrestock://pago-cancelado`, restricted to the app package; assert neither resolves to an app activity.

- [ ] **Step 2: Reproduce the current Android build blocker**

Run: `.\gradlew.bat :app:assembleDebug`
Expected: current Khipu-era source/configuration prevents compilation (including the undefined `escapedKhipuApiKey` and payment references whose dependencies were removed). Preserve the exact diagnostics; the next step removes these obsolete compile blockers.

- [ ] **Step 3: Remove Khipu, financial reporting, and payment persistence**

Remove payment controls/handlers and deep links from `SalidaNuevaActivity`, its layout, and the manifest. Remove Khipu-specific cancellation behavior from `HistoryActivity` and `InventoryRepository`, so historical outputs use the ordinary inventory cancellation/stock-restoration workflow. Change the home card to inventory movement language/history, remove the backend-settings row, and retain saved shortcut compatibility.

Remove payment and financial-report call sites from `MainActivity`; preserve its unrelated inventory migration code. Remove payment-only services, clients, models, DAO/entity, financial report classes, and the `SaleMovementRow` query/model. Keep `data/remote/RetrofitClient.java` and Firebase inventory dependencies.

Add `MIGRATION_6_7`, register it with the existing migration chain, remove the destructive fallback, and remove the undefined Khipu `BuildConfig` field so the obsolete Gradle compile error is fixed.

- [ ] **Step 4: Compile instrumentation tests and confirm the inventory test fails**

Run: `.\gradlew.bat :app:compileDebugAndroidTestJavaWithJavac`
Expected before implementing the atomic helper: main sources compile; test compilation fails on the not-yet-defined `applyMovementAtomically` method.

- [ ] **Step 5: Implement the atomic movement path**

Implement `applyMovementAtomically(...)` in `InventoryRepository`. Inside `database.runInTransaction`, load the current product for the user, validate type/quantity/stock arithmetic, conditionally update stock with `updateStockIfMatches`, and insert the corresponding movement. Throw if the conditional update affects anything other than one row so the transaction rolls back. Have `registerMovement()` call it, keep current `Resource`/error reporting behavior, and start Firebase sync only after the transaction commits.

- [ ] **Step 6: Run the Android checks**

Run: `.\gradlew.bat :app:assembleDebug :app:testDebugUnitTest`
Expected: debug build and unit tests pass. If a device/emulator is available, `.\gradlew.bat :app:connectedDebugAndroidTest` passes the movement, migration, and payment-deep-link tests; product/movement data survives migration and only the obsolete payments table is dropped.

---

### Task 2: Remove the Node payment backend, credentials, and stale documentation

**Files:**
- Modify: `gradle.properties`
- Modify: `local.properties` (preserve `sdk.dir`)
- Modify: `README.md`
- Modify or delete: `README_REFACTORING.md` and `FINAL_STATUS.txt` if they remain tracked and describe Khipu/Render
- Delete: tracked payment backend files under `backend/` (`src/`, `test/`, package manifests, setup docs, and `.env.example`)
- Delete: `backend/.env` (ignored local payment credentials)

**Interfaces:**
- Keep the Google Services plugin, Firebase inventory dependencies, and local Firebase config requirement.
- Remove Khipu keys and `backendBaseUrl`/Render properties. Do not change ignored `backend/node_modules` or payment database files as part of source cleanup.

- [ ] **Step 1: Remove backend source/configuration and update documentation**

Delete the tracked Node payment service/store/tests/manifests and Khipu setup docs. Remove the local payment `.env`, the Khipu key and stale Render URL properties while preserving Android `sdk.dir`. Update the README and any tracked status/refactoring documents to describe inventory-only behavior and Firebase setup.

- [ ] **Step 2: Verify no active payment or Render references remain**

Run: `rg -n -i "khipu|payment-api|backendBaseUrl|render|pago-exitoso|pago-cancelado|reportes financieros|pagos confirmados" app/src/main app/build.gradle gradle.properties local.properties README.md`
Expected: no active source/configuration/UI matches; inspect any remaining historical migration SQL separately.

- [ ] **Step 3: Verify build and tests**

Run: `.\gradlew.bat :app:testDebugUnitTest :app:assembleDebug`
Expected: both tasks succeed and the debug APK is produced. If an emulator/device is available, also run `.\gradlew.bat :app:connectedDebugAndroidTest`.

- [ ] **Step 4: Review the final diff**

Run: `git --no-pager diff --check` and inspect `git --no-pager status --short`.
Expected: no whitespace errors, only approved inventory/Khipu-removal changes, and no generated build artifacts staged or modified.
