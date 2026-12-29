# Eventos de domínio

## Como trafegam

- **Eventos de domínio** saem pelo **outbox** e são publicados no **Redpanda** (API Kafka), com a chave indicada em cada tabela. A ordem vale por chave, e os consumidores são idempotentes.
- **A Notificação** consome os eventos do Redpanda e decide quais viram e-mail. Cada envio vira uma tarefa no **SQS**, que ela mesma usa como fila de trabalho, com retry e DLQ. Os outros contextos não sabem de e-mail.
- **Resposta do PSP ao Checkout** (pagamento confirmado ou recusado) não é evento: é uma porta interna dentro do principal. Vira evento só se o `checkout` for extraído.
- **Comandos síncronos** (reservar, confirmar, trocar titular) não são eventos: estão no [mapa de contextos](context-map.md).

## Catálogo

Chave: id do evento, ou da sessão quando o evento é dela.

| Evento | Nome no código | Quando | Consumido por |
| --- | --- | --- | --- |
| EventoSubmetido | `EventSubmitted` | Produtor envia o evento para aprovação | Suporte |
| EventoAprovado | `EventApproved` | Plataforma aprova o evento | Notificação |
| SessaoPublicada | `EventDayPublished` | Venda agendada; leva o snapshot de setores, mapa e lotes | Inventário, Fila |
| EventoCancelado | `EventCancelled` | Produtor cancela | Checkout (estornos em massa), Repasse, Notificação |
| EventoAdiado | `EventPostponed` | Produtor muda a data | Checkout (reembolso a pedido), Notificação |
| AssentosRemovidosPorEmergencia | `SeatsRemovedForEmergency` | Assentos vendidos retirados por segurança | Inventário, Titularidade, Checkout |

## Fila

Chave: id da sessão.

| Evento | Nome no código | Quando | Consumido por |
| --- | --- | --- | --- |
| SalaAberta | `WaitingRoomOpened` | A sala de espera abre | Notificação |
| PosicaoAtribuida | `QueuePositionAssigned` | Uma pessoa entra na sala e recebe a posição | — (métricas) |
| PosicaoChamada | `QueuePositionCalled` | A posição é liberada para comprar | Notificação |
| PosicaoRecolocada | `QueuePositionRequeued` | Ausente na chamada; recua uma vez (segunda chance) | — |
| PosicaoDescartada | `QueuePositionDropped` | Ausente de novo | Notificação |
| CompradorLiberado | `BuyerAdmitted` | Presença confirmada; token de liberação emitido | — (métricas) |
| FilaPausada | `QueuePaused` | O PSP caiu | Notificação, Suporte |
| FilaRetomada | `QueueResumed` | O PSP voltou | Notificação, Suporte |
| PosicoesLiberadasComoEsgotado | `PositionsReleasedAsSoldOut` | A projeção mostra que essas posições não terão vaga. Ainda não é publicado: a pessoa vê o "esgotado" na página da fila | Notificação |
| FilaEncerrada | `QueueClosed` | Fim da fila | Inventário (decide `RETIDO_PARA_REABERTURA`) |
| ReaberturaAgendada | `SaleReopeningScheduled` | Vagas devolvidas depois do esgotamento viram nova venda | Notificação |

## Inventário

Chave: id da sessão (mantém a ordem das mudanças de estoque de uma sessão).

| Evento | Nome no código | Quando | Consumido por |
| --- | --- | --- | --- |
| ReservaCriada | `HoldCreated` | Reserva feita, com o preço de cada assento travado (quem atravessa a virada paga cada assento pelo lote dele). Leva os itens **pedidos** e os **obtidos**: quando diferem, a reserva foi parcial | Suporte |
| ReservaAguardandoConfirmacao | `HoldAwaitingConfirmation` | O Checkout iniciou a confirmação (pagamento em curso) | — |
| ReservaConfirmada | `HoldConfirmed` | Pagamento confirmado; assentos vendidos | Suporte |
| ReservaExpirada | `HoldExpired` | Prazo venceu (ou recusa do PSP, ou prazo longo) | Checkout |
| ReservaLiberada | `HoldReleased` | O comprador desistiu ou o Checkout mandou liberar; leva o motivo (`BUYER_GAVE_UP`, `PAYMENT_FAILED`, `COOLING_OFF`) | Suporte |
| LoteVirou | `PriceTierAdvanced` | O lote acabou, pela última vaga ou pela data, e o próximo passou a valer. Na virada pela data, sai com a primeira reserva depois dela | Suporte |
| VagasMudaram | `AvailabilityChanged` | O número de vagas da sessão mudou: quantas estão livres e quantas, reservadas e não pagas, ainda podem voltar. No máximo um por segundo em cada sessão | Fila (projeção de "esgotado") |
| VagasDevolvidas | `InventoryReturned` | Vagas voltaram ao estoque ou ficaram retidas para reabertura | Fila (reabertura) |
| TitularDoSlotTrocado | `HolderSlotReassigned` | Troca de titular aceita | Titularidade |

## Checkout

Chave: id do pedido.

| Evento | Nome no código | Quando | Consumido por |
| --- | --- | --- | --- |
| PedidoPago | `OrderPaid` | Fim da saga com sucesso | Titularidade (emite ingressos), Repasse, Notificação, Suporte |
| PedidoCancelado | `OrderCancelled` | Arrependimento ou cancelamento | Titularidade, Notificação, Suporte |
| Estorno | `RefundIssued` | Estorno confirmado pelo PSP | Repasse, Notificação |

## Pagamento

Chave: id do PSP (só há um).

| Evento | Nome no código | Quando | Consumido por |
| --- | --- | --- | --- |
| SaudePspMudou | `PspHealthChanged` | Circuit breaker abriu ou fechou | Fila |

## Titularidade

Chave: id do ingresso, exceto o último (id da sessão).

| Evento | Nome no código | Quando | Consumido por |
| --- | --- | --- | --- |
| IngressoEmitido | `TicketIssued` | Pedido pago; ingresso aguardando aceite | Notificação (convite ao titular) |
| IngressoAceito | `TicketAccepted` | Titular confirmou | Suporte |
| IngressoTransferido | `TicketTransferred` | Transferência concluída | Notificação, Suporte |
| IngressoSemTitular | `TicketLeftWithoutHolder` | Corte chegou sem aceite | Notificação |
| ListaCongelada | `EntryListFrozen` | Corte de transferência da sessão | Check-in |

## Decisões

1. **Liberação da reserva:** evento próprio `HoldReleased`, com o motivo. Separa "liberada pelo Checkout" de "expirou" para a Fila e para o Suporte.
2. **Resposta do PSP:** porta interna no principal, sem evento. Respeita a regra de que os módulos do principal só conversam por portas ou eventos; vira `PaymentConfirmed` e `PaymentDeclined` se o `checkout` for extraído.
3. **E-mails:** a Notificação consome os eventos do Redpanda e é dona da regra "qual evento gera qual e-mail". O SQS é a fila de trabalho interna dela. Assim a diferença entre stream (Redpanda) e fila (SQS) aparece num lugar só.
4. **Reserva parcial:** campo em `HoldCreated` (itens pedidos × obtidos), sem evento separado.
5. **Check-in e Repasse:** sem eventos por enquanto. Entram quando algum consumidor precisar deles.
