# FerreStock

Aplicacion Android para gestionar inventario local y sincronizado con Firebase.

## Funciones

- Registrar, editar y eliminar productos.
- Registrar entradas, salidas y mermas.
- Consultar stock actual e historial de movimientos.
- Anular salidas manuales y reponer el stock.
- Buscar productos y consultar productos por codigo de barras.
- Mostrar reportes e historial basados en movimientos de inventario.
- Mantener datos locales con Room y respaldarlos en Firebase.

## Tecnologia

- Java 11
- AndroidX y Material Design
- Room
- Firebase Authentication y Realtime Database
- ZXing
- Open Food Facts

## Configuracion

La aplicacion requiere el archivo `app/google-services.json` local para Firebase. No se incluyen credenciales ni configuraciones de servicios de pago.

Compilar:

```bat
gradlew.bat :app:assembleDebug
```

Ejecutar pruebas unitarias:

```bat
gradlew.bat :app:testDebugUnitTest
```

## Integracion futura de pagos

La app incluye un contrato neutral para recibir confirmaciones de pago desde:

- API o webhook web.
- Una maquina que comparta datos en red local.
- Un QR o archivo exportado.

Los tres adaptadores estan preparados pero deshabilitados hasta que exista una conexion real. Cuando se configure uno, un evento confirmado se procesara una sola vez y descontara el stock de forma atomica. Los pagos pendientes o cancelados no modificaran el inventario.
