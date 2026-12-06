-- 04.4.3: durable idempotency key of reservation operations confirmed through the AI assistant.
-- action_id is the MongoDB confirmation id. The row is inserted in the same transaction as the reservation
-- write, so after a crash PostgreSQL alone tells whether the operation was applied. New table only: existing
-- reservations and their constraints are untouched.
CREATE TABLE ai_reservation_operations (
    action_id UUID PRIMARY KEY,
    operation VARCHAR(10) NOT NULL CHECK (operation IN ('CREATE', 'CANCEL')),
    guest_user_id UUID NOT NULL REFERENCES users(id),
    reservation_id UUID NOT NULL REFERENCES reservations(id),
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);
-- A reservation is created by at most one confirmation and cancelled by at most one confirmation.
CREATE UNIQUE INDEX ux_ai_reservation_operations_reservation ON ai_reservation_operations(reservation_id, operation);
