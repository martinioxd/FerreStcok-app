# Configurar pagos Khipu para la demo

La app no debe llamar a Khipu directamente ni contener la clave de la cuenta.
El backend crea el pago, conserva la clave y verifica el resultado antes de
confirmar la venta y descontar stock.

> Antes de generar o compartir un APK, retira la propiedad Gradle heredada
> `khipuApiKey` y el campo `BuildConfig.KHIPU_API_KEY` de la configuración de
> Android, y rota esa clave en Khipu. El flujo Android ya no usa llamadas
> directas, pero esa configuración heredada aún puede incluir la clave dentro
> del APK.

## Preparar el backend

1. Usa Node.js 20 o posterior e instala las dependencias desde `backend` con
   `npm ci`.
2. Copia `.env.example` a `.env` en el servidor (no lo subas al repositorio).
3. Configura `KHIPU_API_KEY` con la clave de desarrollador de Khipu en las
   variables privadas del servidor.
4. Configura `PUBLIC_BASE_URL` con la URL HTTPS pública del backend y usa esa
   misma URL para `FRONTEND_URL`.
5. Configura `DATABASE_PATH` en almacenamiento persistente del servicio. El
   backend necesita conservar las órdenes para procesar notificaciones y
   verificar pagos.
6. Publica el backend y comprueba su endpoint `/health`. Khipu debe poder
   alcanzar el endpoint `/api/payments/khipu/webhook`.

No uses `localhost`, una IP privada ni una URL HTTP: el teléfono y Khipu deben
poder alcanzar el backend por HTTPS desde Internet.

## Configurar la app en el teléfono

1. Instala el APK debug.
2. Abre **Configuración > Backend de pagos** e ingresa la URL HTTPS pública,
   sin una ruta de API ni parámetros (por ejemplo, `https://pagos.example.com`).
3. En **Salida nueva**, selecciona producto y cantidad y toca **Cobrar con
   Khipu**. FerreStock abrirá el checkout alojado por Khipu en el mismo teléfono.
4. Completa o cancela el flujo de Khipu y vuelve a FerreStock. También puedes
   usar **Reintentar / consultar pago** para sincronizar un pago que quedó en
   cola.

FerreStock no solicita ni almacena credenciales bancarias. El checkout de Khipu
se completa en el navegador o app bancaria del mismo teléfono; no hace falta un
segundo teléfono. No marques una venta como pagada manualmente: solo el estado
verificado por el backend autoriza el descuento de stock.

Las credenciales de desarrollador y los pagos de prueba deben usarse según el
modo habilitado por Khipu. Una operación en cola no se ha creado ni confirmado
en Khipu y no aparece como pago recibido.
