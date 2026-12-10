# FerreStock

Aplicación Android de gestión de inventario y ventas con backend Node.js/Express para pagos con Khipu y reportes financieros.

## Arquitectura

- **Android (`app/`)**: Java, Material 3, Room (persistencia local), Firebase Auth + Realtime Database, Retrofit2/OkHttp para comunicación con el backend y MariaDB JDBC (`MariaDbConfig`).
- **Backend (`backend/`)**: Node.js + Express (`backend/src/app.js`), SQLite (`better-sqlite3`), integración con Khipu API 3.0 (`backend/src/khipu-service.js`) y reportes financieros (`backend/src/financial-report-service.js`).

## Variables de entorno (Backend / Render)

Configura estas variables en `backend/.env` (local) o en el panel de Render (ver `backend/.env.example`):

- `KHIPU_API_KEY`: Clave de API de Khipu (obligatoria).
- `PUBLIC_BASE_URL`: URL pública HTTPS del backend (obligatoria).
- `FRONTEND_URL`: URL pública HTTPS permitida para CORS (obligatoria).
- `PAYMENT_GATEWAY_FEE_PERCENT`: Porcentaje de comisión (por defecto `1.49`).
- `PORT`: Puerto HTTP (por defecto `3001`; en Render se inyecta automáticamente).
- `NODE_ENV`: `development` o `production`.
- `DATABASE_PATH`: Ruta al archivo SQLite (por defecto `./data/payments.sqlite`).

## Variables `BuildConfig` / `local.properties` (Android)

En `app/build.gradle` se leen propiedades de Gradle (`local.properties`) o variables de entorno y se exponen en `BuildConfig`:

- `backendBaseUrl` / `BACKEND_BASE_URL` → `BuildConfig.BACKEND_BASE_URL` (por defecto `"https://ferrestock-backend.onrender.com/"`)
- `khipuApiKey` / `KHIPU_API_KEY` → `BuildConfig.KHIPU_API_KEY`
- `mariadbHost` / `MARIADB_HOST` → `BuildConfig.MARIADB_HOST`
- `mariadbPort` / `MARIADB_PORT` → `BuildConfig.MARIADB_PORT` (por defecto `3306`)
- `mariadbDatabase` / `MARIADB_DATABASE` → `BuildConfig.MARIADB_DATABASE`
- `mariadbUsername` / `MARIADB_USERNAME` → `BuildConfig.MARIADB_USERNAME`
- `mariadbPassword` / `MARIADB_PASSWORD` → `BuildConfig.MARIADB_PASSWORD`

## Cómo añadir rutas al backend

1. Crea o actualiza el servicio correspondiente en `backend/src/` (por ejemplo, un nuevo módulo de servicio).
2. Registra la ruta dentro de `createApp({ config, store, khipuService, logger })` en `backend/src/app.js` usando `app.get(...)` o `app.post(...)`.

## Pasos para compilar

### Backend
```bash
cd backend
npm install
npm start
```

### Android
1. Coloca `app/google-services.json` y configura tus propiedades en `local.properties`.
2. Compila desde Android Studio o con Gradle:
```bash
./gradlew assembleDebug
```
