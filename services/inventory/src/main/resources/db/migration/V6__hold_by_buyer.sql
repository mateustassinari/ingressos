-- O limite de ingressos por conta: conta os assentos das reservas que valem, de uma conta numa sessão.
CREATE INDEX hold_buyer_idx ON hold (event_day_id, buyer_id)
    WHERE status IN ('ACTIVE', 'AWAITING_CONFIRMATION', 'CONFIRMED');
