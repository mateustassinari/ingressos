-- Um pedido por reserva e comprador, não só por reserva. Com a unicidade só pela reserva, quem
-- soubesse o id da reserva de outra pessoa criaria um pedido nela (que o Inventário recusa e termina
-- não pago) e impediria o dono de pagar. Só o dono passa da conferência do Inventário, então nunca há
-- dois pedidos andando para a mesma reserva.
ALTER TABLE checkout.orders DROP CONSTRAINT orders_hold_unique;
ALTER TABLE checkout.orders ADD CONSTRAINT orders_hold_buyer_unique UNIQUE (hold_id, buyer_id);
