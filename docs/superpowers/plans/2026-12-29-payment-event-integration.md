# Payment Event Integration Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Preparar contratos e idempotencia para descuentos automaticos de stock desde API/webhook, maquina local o QR/archivo.

**Architecture:** El codigo central recibira un modelo neutral `PaymentEvent`, verificara duplicados en Room y registrara todas las salidas atomicamente. Tres adaptadores quedaran preparados como interfaces, sin implementar proveedores ni credenciales reales.

**Tech Stack:** Java 11, AndroidX, Room, LiveData, JUnit.

**Spec:** `docs/superpowers/specs/2026-12-29-payment-event-integration-design.md`

## Global Constraints

- Solo procesar eventos con estado `CONFIRMED`.
- Usar `externalPaymentId` como clave de idempotencia.
- Ejecutar validacion, movimientos y cambios de stock dentro de una sola transaccion Room.
- Revertir todo el evento si una cantidad o fila falla.
- No anadir credenciales, URLs, SDKs de pagos o dependencias externas.
- Mantener intactos los flujos manuales existentes.

## Review Focus

- Dos entregas del mismo pago deben descontar una sola vez; probar `duplicateConfirmedEventIsIgnored`.
- Una fila con stock insuficiente debe revertir todas las filas; probar `insufficientStockRollsBackWholeEvent`.
- Un evento pendiente o cancelado no debe cambiar stock ni movimientos; probar `nonConfirmedEventDoesNotChangeInventory`.
- Cantidades cero o negativas deben rechazar todo el evento; probar `invalidItemQuantityRejectsWholeEvent`.
- Una cantidad que desborde stock no debe aplicar parcialmente; probar `overflowStockRollsBackWholeEvent`.

---

### Task 1: Contrato neutral del evento

**Files:**
- Create: `app/src/main/java/com/example/myapplication/data/payment/PaymentEvent.java`
- Create: `app/src/main/java/com/example/myapplication/data/payment/PaymentEventItem.java`
- Create: `app/src/main/java/com/example/myapplication/data/payment/PaymentEventStatus.java`
- Create: `app/src/main/java/com/example/myapplication/data/payment/PaymentEventSource.java`
- Create: `app/src/main/java/com/example/myapplication/data/payment/PaymentEventReceiver.java`
- Test: `app/src/test/java/com/example/myapplication/data/payment/PaymentEventTest.java`

**Interfaces:**
- `PaymentEvent(String externalPaymentId, PaymentEventStatus status, PaymentEventSource source, long occurredAt, List<PaymentEventItem> items)`.
- `PaymentEventItem(int productId, String barcode, int quantity, long unitPriceMinor)`.
- `PaymentEventReceiver.process(PaymentEvent event)`.

- [ ] **Step 1: Write the failing test**

Create `PaymentEventTest` asserting:
- A confirmed event with one valid item is accepted.
- A null or blank external ID is rejected.
- A null or empty item list is rejected.
- Negative or zero quantities are rejected.
- Exactly one source of `WEBHOOK_API`, `LOCAL_MACHINE` or `QR_FILE` is required.

- [ ] **Step 2: Run test and verify it fails**

Run: `.\gradlew.bat :app:testDebugUnitTest --tests com.example.myapplication.data.payment.PaymentEventTest`

Expected: compilation failure because the payment contract classes do not exist.

- [ ] **Step 3: Implement the minimal contract**

Create immutable-ish value classes with constructors and getters. Reject invalid constructor input with `IllegalArgumentException`. Keep no Android, network or provider dependencies.

- [ ] **Step 4: Run test and verify it passes**

Run: `.\gradlew.bat :app:testDebugUnitTest --tests com.example.myapplication.data.payment.PaymentEventTest`

Expected: PASS.

### Task 2: Persistencia idempotente

**Files:**
- Create: `app/src/main/java/com/example/myapplication/data/local/entity/ProcessedPaymentEventEntity.java`
- Create: `app/src/main/java/com/example/myapplication/data/local/dao/ProcessedPaymentEventDao.java`
- Modify: `app/src/main/java/com/example/myapplication/data/local/AppDatabase.java`
- Test: `app/src/androidTest/java/com/example/myapplication/data/local/AppDatabasePaymentEventMigrationTest.java`

**Interfaces:**
- Entity key: `externalPaymentId`.
- DAO: `insertIgnore(...)`, `getByExternalPaymentId(...)`, `markProcessed(...)`.

- [ ] **Step 1: Add migration and DAO tests**

Create an instrumentation test that verifies a database upgrade from 7 to 8 creates `processed_payment_events`, preserves products and movements, and stores only one row per external ID.

- [ ] **Step 2: Run test and verify it fails**

Run: `.\gradlew.bat :app:compileDebugAndroidTestJavaWithJavac`

Expected: failure because the entity, DAO or migration does not exist.

- [ ] **Step 3: Implement migration 7 to 8**

Add entity and DAO. Create `MIGRATION_7_8` and register it in `getInstance`.

- [ ] **Step 4: Run tests and verify green**

Run migration instrumentation test when an emulator/device is available.

### Task 3: Procesador atomico

**Files:**
- Create: `app/src/main/java/com/example/myapplication/data/payment/PaymentEventProcessor.java`
- Modify: `app/src/main/java/com/example/myapplication/data/repository/InventoryRepository.java`
- Test: `app/src/androidTest/java/com/example/myapplication/data/payment/PaymentEventProcessorTest.java`

**Interfaces:**
- `PaymentEventProcessor.process(AppDatabase database, int userId, PaymentEvent event)`.
- `InventoryRepository.processPaymentEvent(PaymentEvent event)`.

- [ ] **Step 1: Write processor regression tests**

Test duplicate events, insufficient stock rollback, pending/cancelled events, invalid quantities and multi-item rollback in an in-memory Room database.

- [ ] **Step 2: Run test and verify it fails**

Run: `.\gradlew.bat :app:compileDebugAndroidTestJavaWithJavac`

Expected: failure because processor classes do not exist.

- [ ] **Step 3: Implement the processor**

For confirmed events, mark the external ID first, resolve products by ID or barcode, validate every item, call the existing atomic movement helper for each row, and leave the event marked as processed. Return all stock changes atomically.

- [ ] **Step 4: Run tests and verify green**

Run available instrumentation tests and full debug build.

### Task 4: Adaptadores preparados

**Files:**
- Create: `app/src/main/java/com/example/myapplication/data/payment/adapters/WebhookApiPaymentReceiver.java`
- Create: `app/src/main/java/com/example/myapplication/data/payment/adapters/LocalMachinePaymentReceiver.java`
- Create: `app/src/main/java/com/example/myapplication/data/payment/adapters/QrFilePaymentReceiver.java`
- Test: `app/src/test/java/com/example/myapplication/data/payment/PaymentReceiverRegistrationTest.java`

**Interfaces:**
- Each adapter implements `PaymentEventReceiver`.
- Initially each adapter throws `IllegalStateException("Payment receiver not configured")` and does not perform network, I/O or stock operations.
- The app exposes no credentials or URLs.

- [ ] **Step 1: Write receiver contract test**

Assert all three adapters implement `PaymentEventReceiver` and return or throw the explicit not-configured state before processing real data.

- [ ] **Step 2: Verify test fails**

Run unit test for the missing adapters.

- [ ] **Step 3: Implement placeholders**

Create the three classes with the shared interface. Leave configuration hooks as protected methods for future concrete implementations.

- [ ] **Step 4: Verify and build**

Run unit tests and `.\gradlew.bat :app:testDebugUnitTest :app:assembleDebug`.

### Task 5: Documentar activacion futura

**Files:**
- Modify: `README.md`

- [ ] **Step 1: Add integration section**

Document the neutral event format, supported sources and the rule that a confirmed event discounts stock once.

- [ ] **Step 2: Final verification**

Run `git diff --check` and `.\gradlew.bat :app:testDebugUnitTest :app:assembleDebug`.
