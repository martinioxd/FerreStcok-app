# FerreStock: integracion futura de pagos

## Intento

Dejar preparada la app para descontar inventario automaticamente cuando una venta confirmada llegue desde una API/webhook, una maquina local o un QR/archivo. Esta fase no conecta ni cobra con ningun proveedor real.

## Objetivos

- Definir un formato comun de evento de pago independiente del proveedor.
- Procesar pagos confirmados una sola vez mediante un identificador externo unico.
- Descontar stock y crear movimientos de salida dentro de una sola transaccion Room.
- Permitir tres adaptadores futuros sin cambiar el proceso central de inventario.
- Rechazar eventos incompletos, cantidades invalidas o stock insuficiente.

## Fuera de alcance

- Credenciales, SDKs o contratos reales de pasarelas de pago.
- Cobro directo desde la app.
- Facturacion, devoluciones automaticas o reportes contables.
- Servidores, puertos o permisos de red externos.

## Enfoques considerados

1. **Contrato comun e idempotente (elegido):** una interfaz recibe `PaymentEvent`, la convierte al modelo interno y la aplicacion procesa cada venta una sola vez.
2. **Integracion directa de una pasarela:** acopla el inventario a una empresa concreta y obliga a reescribir codigo al cambiar de proveedor.
3. **Descuento manual desde el movimiento:** conserva la operacion manual actual, pero no permite automatizacion futura.

## Diseno

- `PaymentEvent` contiene `externalPaymentId`, `status`, `items` y `occurredAt`. Cada item contiene `productId` o `barcode`, `quantity` y `unitPriceMinor`.
- `PaymentEventStatus` acepta `CONFIRMED`, `PENDING` y `CANCELLED`. Solo `CONFIRMED` modifica stock.
- `PaymentEventSource` identifica `WEBHOOK_API`, `LOCAL_MACHINE` o `QR_FILE` sin almacenar secretos ni URLs.
- `PaymentEventProcessor` registra el identificador externo antes de procesar el stock y valida todas las filas.
- El procesamiento y el registro de movimientos ocurren dentro de `AppDatabase.runInTransaction`.
- Un segundo evento con el mismo `externalPaymentId` es ignorado sin duplicar movimientos ni stock.
- Cada item confirmado genera un movimiento `SALIDA` con la referencia externa en las notas o metadatos disponibles.
- Cualquier error revierte todos los movimientos y cambios de stock del evento.
- Los adaptadores reales quedan como implementaciones futuras de `PaymentEventReceiver`; el codigo central no dependera de una API concreta.

## Persistencia

Se reutiliza la version actual de Room y se agrega una entidad `ProcessedPaymentEvent` con:

- `external_payment_id` como clave primaria.
- `source`.
- `status`.
- `received_at`.
- `processed_at`.
- `error_message`.

No se restaura la tabla antigua `payments`; esta entidad nueva sera especifica para eventos idempotentes de ventas futuras.

## Consideraciones

- El mismo identificador externo puede llegar por dos canales; debe tener prioridad sobre el canal.
- Si falla una fila, no se procesa ninguna fila del evento.
- Los eventos pendientes no deben quedar registrados como ventas confirmadas.
- Las cancelaciones no repongan stock automaticamente; esa devolucion sera una operacion futura explicita.
- La sincronizacion con Firebase ocurre solo despues de confirmar el commit local.
