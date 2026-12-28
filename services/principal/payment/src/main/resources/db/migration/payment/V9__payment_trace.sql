-- O rastro do pedido que criou a cobrança: o aviso do PSP, que chega depois, ganha um link para ele (ADR 15).
ALTER TABLE payment.psp_payment ADD COLUMN trace_parent varchar(55);
