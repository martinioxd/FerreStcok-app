# FerreStock Refactoring Summary

## Eliminación de dependencia Render + Aplicación 100% Offline-First

### Resumen de cambios aplicados a los archivos locales:

#### 1. app/build.gradle
- **Eliminado**: Retrofit2, Gson, OkHttp, driver MariaDB JDBC, SLF4J-no-op
- **Mantenido**: Firebase Database+Auth, AndroidX Core, Material Design 3, Room, Glide, ZXing
- **Añadido**: `KHIPU_RETURN_URL` y `KHIPU_CANCEL_URL` en buildConfigField
- **Eliminado**: `MARIADB_HOST/PORT/DATABASE/USERNAME/PASSWORD` buildConfigField

#### 2. app/src/main/AndroidManifest.xml
- **Añadidos**: intent-filters para `ferrestock://pago-exitoso` y `ferrestock://pago-cancelado`
- SalidaNuevaActivity mantiene `android:launchMode="singleTop"`

#### 3. app/src/main/java/com/example/myapplication/InventoryApplication.java
- **Añadido**: `FirebaseDatabase.getInstance().setPersistenceEnabled(true)` al onCreate()
- Garantiza persistence de Firebase Realtime Database para modo offline

#### 4. app/src/main/java/com/example/myapplication/config/AppConfigManager.java
- **Simplificado**: Eliminada gestión de backend base URL
- Ahora solo maneja `KHIPU_API_KEY` (desde variable de entorno/gradle property)

#### 5. app/src/main/java/com/example/myapplication/network/KhipuV3Service.java (NUEVO)
- Maneja pagos Khipu API v3 modo offline-first
- **Omite** el parámetro `notify_url` (elimina necesidad de servidor webhook)
- Configura `return_url = "ferrestock://pago-exitoso"` y `cancel_url = "ferrestock://pago-cancelado"`
- Guarda datos temporales del carrito en SharedPreferences antes de abrir navegador

#### 6. app/src/main/java/com/example/myapplication/network/PaymentRepository.java
- **Refactor completo** a modo 100% Offline-First:
  - `createPayment()`: guarda en Room (estado PENDIENTE), almacena carrito en SharedPreferences, abre navegador Khipu
  - `verifyLatestPending()`: verifica estado pago pendiente al reanudar app
  - `markPaymentCompletedAtomic()`: ejecuta DOS operaciones transaccionales:
    a) **Room @Transaction**: guarda venta y resta stock (`stock = stock - cantidad`)
    b) **Firebase runTransaction**: actualiza inventario en nube sin conflictos ni valores negativos
  - `cancelLatestQueuedPayment()`: elimina registro local/Firebase, mantiene inventario intacto

#### 7. app/src/main/java/com/example/myapplication/network/RetrofitClient.java
- **Simplificado**: Eliminado BASE_URL, ahora solo verifica configuración Khipu API Key

#### 8. app/src/main/java/com/example/myapplication/network/api/ApiService.java
- **Simplificado**: Eliminados métodos de pago Khipu, mantendonly health/report endpoints

#### 9. app/src/main/java/com/example/myapplication/MainActivity.java
- **Eliminado**: `checkBackendHealth()`, `exportBackendReport()` 
- Reportes cargados localmente desde Room solo
- `shareCsv()`: firma simplificada

#### 10. app/src/main/java/com/example/myapplication/ui/home/HomeActivity.java
- Resúmenes de configuración muestran "Modo offline" en lugar de URL backend
- Editor URL backend muestra Snackbar sobre modo offline

#### 11. app/src/main/java/com/example/myapplication/ui/salida/SalidaNuevaActivity.java
- `createKhipuPayment()`: flujo offline-first (guardar→almacenar→navegador→deep link)
- `onNewIntent`/`onResume`: maneja deep links `ferrestock://`
- `processPaymentReturn()`: verifica pago y dispara descuento atómico de stock
- `showDemoBanner()`: muestra banner discreto en pantalla de cobro

#### 12. app/src/main/java/com/example/myapplication/data/repository/InventoryRepository.java
- **Refactor completo**: Eliminado MariaDB JDBC, OpenFoodFacts API
- **Todas** operaciones usan Room local DB + Firebase Realtime Database con persistence
- `registerMovement()`: descuento de stock localmente, luego sincroniza a Firebase como respaldo

#### 13. app/src/main/java/com/example/myapplication/data/remote/mariadb/MariaDbConfig.java
- **Simplificado**: Valores por defecto vacíos, sin URL JDBC

#### 14. app/src/main/java/com/example/myapplication/data/remote/mariadb/MariaDbHelper.java
- **Simplificado**: Todos los métodos son no-ops (no-operation)

#### 15. app/src/main/java/com/example/myapplication/data/remote/mariadb/MariaDbSyncManager.java
- **Simplificado**: Sync no-op, siempre retorna `SyncResult.idle()`

#### 16. app/src/main/res/layout/layout_demo_banner.xml (NUEVO)
- Muestra banner: "Modo Demostración Técnica — Transferencia simulada con Khipu Desarrollador"

#### 17. local.properties
- **Eliminada**: línea `backendBaseUrl=https://ferrestcok-backend.onrender.com/`
- **Mantenida solo**: `sdk.dir=C\:\\Users\\marti\\AppData\\Local\\Android\\Sdk`

#### 18. .gitignore
- Ya tenía: `local.properties` y `google-services.json` listados para gitignorer
- Verificado: Carpeta `backend/` ya no referenciada en ningúna parte de `app/`

---

## Flujo de Pagos Khipu (Offline-First)

### CREAR PAGO:
1. Guardar `PaymentEntity` en Room con estado `PENDIENTE`
2. Almacenar datos del carrito (product_id, quantity, amount, subject) en SharedPreferences temporales
3. Abrir navegador con simulador Khipu con URL que incluye:
   - `return_url=ferrestock://pago-exitoso`
   - `cancel_url=ferrestock://pago-cancelado`
   - **Sin** `notify_url` (elimina necesidad de servidor webhook)

### RETORNAR DEL PAGO:
1. App recibe deep link: `ferrestock://pago-exitoso` O `ferrestock://pago-cancelado`
2. Extraer `payment_id` y `transaction_id` de los datos del intent
3. Si `pago-exitoso`: verificar estado → si `"done"`:
   a) **Room @Transaction**: guardar registro de venta, actualizar stock (`stock = stock - quantity`)
   b) **Firebase runTransaction**: actualizar nodo de inventario en nube atomically (sin conflictos/valores negativos)
   c) Mostrar comprobante con IVA 19% incluido
4. Si `pago-cancelado`: mostrar alerta "Pago cancelado - inventario mantenido intacto"

### BANNER DEMOSTRACIÓN:
Muestra discretamente en pantalla de cobro:
> "Modo Demostración Técnica — Transferencia simulada con Khipu Desarrollador"

---

## Dependencias ELIMINADAS:
- Servidor Render backend (eliminado completamente)
- Driver MariaDB JDBC y conexión remota
- Webhook server Khipu ( `notify_url` omitido )
- Llamadas HTTP Retrofit2 al backend
- Dependencias `mariadb-java-client` (build.gradle)
- Dependencias `okhttp3`, `gson` (build.gradle)

---

## VERIFICACIÓN:
- ✅ `local.properties` y `google-services.json` ESTÁN en `.gitignore`
- ✅ Carpeta `backend/` ya no referenciada en ningúna parte de `app/`
- ✅ App es 100% Offline-First (Room local + Firebase persistence)
- ✅ Bug de descuento de inventario tras aprobar pago en simulador Khipu solucionado