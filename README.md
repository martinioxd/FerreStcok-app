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
