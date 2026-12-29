# FerreStock: inventario sin ventas ni pagos

## Intención

Dejar FerreStock como una aplicación de gestión de inventario local/offline-first. El usuario podrá gestionar productos y registrar entradas, salidas y mermas manuales; la app no ofrecerá cobros, pagos ni registro de ventas.

## Objetivos

- Conservar catálogo, cantidades y atributos de productos existentes, entradas/salidas/mermas, historial de movimientos y sincronización Firebase que ya usa el inventario.
- Retirar Khipu, la capa de pagos y el backend de pagos alojado antes en Render.
- Evitar que accesos, pantallas, deep links, claves o reportes financieros sigan anunciando funciones de pago/venta.
- Mantener los productos y movimientos actuales al actualizar la base Room.
- Registrar cada movimiento de inventario y su cambio de stock en una sola transacción Room, con rechazo de cantidades inválidas o stock insuficiente.

## Fuera de alcance

- No integrar otra pasarela, backend, facturación ni contabilidad.
- No quitar las salidas o mermas manuales: son movimientos necesarios para que el stock represente lo que ocurre físicamente.
- No cambiar la arquitectura de sincronización de inventario con Firebase ni el flujo normal de usuarios.

## Enfoques considerados

1. **Retirar pagos y conservar movimientos manuales (elegido):** mantiene la utilidad de inventario y permite ajustar stock por recepción, despacho o pérdida, sin llamar a esos movimientos ventas.
2. **Quitar también salidas y mermas:** reduce funciones, pero deja sin una forma correcta de representar despachos y pérdidas; no satisface el objetivo de gestionar inventario.

## Diseño

- El formulario de salida conservará únicamente el registro manual de salida/merma y su validación de stock. Se eliminarán los botones y flujos de cobro, consulta/cancelación de pagos, datos temporales de carrito y deep links Khipu.
- Se eliminarán los componentes Android usados solo para pagos: repositorio/servicio Khipu, entidad/DAO de pagos y modelos/API de pagos. La tarjeta o acceso que hoy comunica pagos/reportes financieros se convertirá en acceso a movimientos del inventario; se retirarán el reporte financiero, la exportación de ventas y el generador de PDF financiero.
- Se eliminarán los ajustes de URL de backend que ya no tienen función, las referencias a Khipu/Render y el backend Node de pagos junto con su configuración y documentación. La sincronización de inventario Firebase queda intacta.
- Room avanzará a versión 7 con una migración desde la versión 6 que elimina únicamente la tabla `payments`; productos y movimientos permanecen. La ruta de migración desde versiones anteriores seguirá encadenada y no usará una migración destructiva como respaldo.
- El registro manual de entrada, salida o merma calculará contra el stock actual dentro de `runInTransaction`; si cantidad, stock disponible o escritura del movimiento fallan, se revertirá también el cambio de stock. La sincronización Firebase se iniciará solo después del commit local.
- Se eliminará el modelo de filas de venta usado solo para reportes. Las salidas históricas asociadas a Khipu permanecerán como movimientos de inventario y se podrán gestionar como salidas normales; no se crearán nuevos registros de pago.
- La configuración visual de backend en Ajustes desaparecerá. En Inicio, el acceso que hoy anuncia pagos/reportes financieros abrirá el historial de movimientos.
- Se actualizará el README para describir la app de inventario sin pagos/backend.

## Verificación

- Compilar `assembleDebug` y correr los tests existentes disponibles.
- Comprobar que ya no hay referencias Android activas a Khipu/pagos/backend Render.
- Verificar migración Room 6→7: los productos y movimientos existentes se conservan y la tabla `payments` desaparece.
- Verificar el flujo de salida/merma: permite cantidades válidas, impide stock negativo y registra el movimiento normalmente.
- Verificar que Inicio/Ajustes ya no ofrezcan reportes de ventas, Khipu ni configuración de Render.

## Consideraciones

- La migración elimina el historial de la tabla local `payments`; no elimina productos ni movimientos.
- El archivo Firebase de configuración sigue siendo requerido para las funciones Firebase y debe configurarse localmente en cada entorno.
- El usuario debe rotar las claves Khipu que hayan sido expuestas previamente en archivos de configuración.
