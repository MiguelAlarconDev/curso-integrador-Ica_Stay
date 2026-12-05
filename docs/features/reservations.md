# Reservas de habitación

**Estado:** implementación parcial; creación, consulta y pagos simulados implementados; cancelación pendiente.

**Responsable:** por asignar.  
**Actualizado:** 2026-10-16.

## Objetivo

Un usuario autenticado reserva una habitación específica disponible para un intervalo de noches. El sistema la retiene durante **15 minutos** mientras espera el pago.

## Actores y permisos

| Actor | Capacidad | Alcance |
|---|---|---|
| `USER` | Crear, consultar y cancelar reserva pendiente; consultar sus reservas | Solo propias |
| `HOTEL_ADMIN` | Consultar reservas de su hotel | Solo hotel cuyo `admin_user_id` coincide con su identidad |
| `SUPER_ADMIN` | Consultar reservas globales | Plataforma |

Los permisos se verifican en el backend al consultar cada ID; el cliente no suministra `guest_user_id` ni puede escoger propietario.

## Flujo principal

1. `USER` consulta habitaciones disponibles indicando ingreso, salida y huéspedes.
2. Elige una habitación física y solicita reservarla.
3. El core verifica identidad, fechas futuras, capacidad, estado de la habitación y disponibilidad bajo bloqueo transaccional.
4. El core calcula y guarda precio total y crea `PENDING_PAYMENT` con vencimiento en 15 minutos.
5. Se devuelve `reservationId`, `expiresAt`, importe y estado; en una etapa posterior se inicia el pago mediante `payment-service`.
6. Cuando el servicio de pagos verifique la aprobación por un canal confiable, el core revalida la vigencia y confirma la reserva una sola vez.

## Estados y transiciones

```mermaid
stateDiagram-v2
    [*] --> PENDING_PAYMENT
    PENDING_PAYMENT --> CONFIRMED: pago válido a tiempo
    PENDING_PAYMENT --> EXPIRED: vence
    PENDING_PAYMENT --> CANCELLED: usuario cancela
    CONFIRMED --> CANCELLED: política posterior por definir
```

`EXPIRED` puede ser estado lógico calculado por fecha antes de persistirse. Cancelar `CONFIRMED` queda fuera del primer incremento hasta definir devolución. `COMPLETED` puede agregarse cuando exista gestión de estadía.

## Alternativas y errores

- Fecha de salida igual/anterior al ingreso, fecha pasada, cantidad de huéspedes inválida o superior a capacidad → `400`.
- Habitación inexistente → `404`; inactiva u ocupada → `409`.
- Dos solicitudes concurrentes para la misma habitación y fechas → a lo sumo una retención activa; la otra recibe `409`.
- Si la retención vence, ya no impide otra reserva, aunque el job de limpieza no haya corrido.
- Pago fallido → permanece pendiente hasta vencer o puede cancelarse explícitamente; el estado externo no equivale a confirmación.
- Pago tardío o repetido → no confirmar una reserva vencida/cancelada ni crear una nueva; registrar incidencia y conciliar posible devolución.
- Falla del servicio de pagos → mantener reserva pendiente hasta el vencimiento, informar que el inicio de pago no está disponible; evitar estados confirmados sin prueba de pago.
- Acceso a reserva ajena o de otro hotel → `403` (sin exponer detalles privados).

## Datos y contratos

`reservations`: `id`, `guest_user_id`, `room_id`, `check_in`, `check_out`, `guests`, `status`, `expires_at`, `nightly_price_snapshot`, `total_amount`, `currency`, fechas de auditoría. Referencia de pago separada. Ver [modelo ER](../architecture/database.md) y [API mínima](../architecture/api.md).

Las fechas de estancia usan `YYYY-MM-DD`, fin exclusivo; `expiresAt` es timestamp con zona, serializado en ISO 8601. `guest_user_id` se deriva del token. El servidor calcula precio y caducidad; no acepta esos valores desde el cuerpo de la solicitud.

## Estados de interfaz

Mostrar búsqueda/carga, habitaciones sin resultados, disponibilidad cambiada (`409`), reserva pendiente con contador basado en `expiresAt`, expiración, confirmación y fallo recuperable del pago. El contador visual no reemplaza la validación del servidor.

## Criterios de aceptación

- [ ] Una reserva válida retiene una habitación concreta por 15 minutos y devuelve fecha exacta de vencimiento.
- [ ] Una segunda reserva solapada no puede crearse mientras la primera esté activa, incluso con solicitudes concurrentes.
- [ ] Un intervalo que comienza en `check_out` de otra reserva no se considera solapado.
- [ ] Vencida la retención, vuelve a aparecer disponible aunque no se haya ejecutado limpieza.
- [ ] Un `USER` solo ve sus reservas y un `HOTEL_ADMIN` solo las de su hotel; `SUPER_ADMIN` ve todas.
- [ ] Un pago tardío o duplicado no produce confirmaciones erróneas.
- [ ] Se conservan importe, moneda y precio por noche al momento de crear la reserva.

## Primer incremento y pendientes

2026-10-19 (7.3.3): crear reserva mantiene la comprobación de hotel ACTIVE (404
si está inactivo), ahora bajo bloqueo compartido del hotel después de bloquear la
habitación. Se coordina con la desactivación global sin cambiar reservas previas.
Ver [detalle y estado administrativo](superadmin-edit-hotel.md).

La confirmación transaccional mediante endpoint autenticado de simulación se incorpora en [pagos simulados 6.2/6.3](simulated-payments.md). Integración real de MercadoPago, cancelación, políticas de reembolso y facturación siguen pendientes.

[Notion](https://app.notion.com/p/3e82918d49f4817f94f1c329d2ff194f?pvs=204) · [Decisiones](../decisions/architecture-decisions.md)

## FIX-07 — Máximo 4 huéspedes por reserva (2026-12-04)

`ReservationLimits.MAX_GUESTS = 4`. Una reserva admite de 1 a `min(4, capacidad)` huéspedes.
`POST /reservations` y la búsqueda de disponibilidad responden 400 por encima de 4, aunque la
habitación tenga más capacidad. La consulta de la IA pide entre 1 y 4. El frontend usa un
selector de 1 a 4 y vuelve a comprobar la capacidad antes de enviar. Sin migraciones: las
reservas históricas no cambian. La capacidad de una habitación puede seguir siendo mayor que 4.
