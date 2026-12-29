# Glossário

## Termos

| Termo | Nome no código | Significado | Contexto | Observação |
| --- | --- | --- | --- | --- |
| **Evento** | `Event` | O guarda-chuva comercial (ex.: "Rock in Rio 2027", "Peça X") | Catálogo, Repasse | Tem produtor, aprovação e repasse. **Não** tem estoque nem fila |
| **Sessão** | `EventDay` | Uma data e horário de um evento | Catálogo, Fila, Inventário, Check-in | Tem setores, lotes, fila, limites por CPF, corte de transferência e portaria |
| **Setor** | `Section` | Área da sessão, em um de dois modos | Catálogo (definição), Inventário (estoque) | Modos: `GENERAL_ADMISSION` (capacidade, pista) e `RESERVED_SEATING` (numerado) |
| **Assento** | `Seat` | Lugar específico de um setor numerado | Inventário | Unidade de disputa e de consistência no setor numerado (ADR-002) |
| **Mapa** | `SeatMap` | Disposição dos assentos de um setor | Catálogo | Congelado após a primeira venda no setor; só muda por mudança emergencial |
| **Lote** | `PriceTier` | Faixa de preço de um setor com gatilho de virada (quantidade vendida ou data, o que vier primeiro) | Catálogo (tabela), Inventário (lote vigente) | **Não é saco de vagas**: o estoque é do setor. O preço só sobe |
| **Lote vigente** | `currentPriceTier` | O lote cujo preço vale agora no setor | Inventário | Virada é invariante "agora" |
| **Estoque do setor** | `SectionInventory` | Contadores disponível, reservado e vendido de um setor por capacidade | Inventário | Ponto quente do pico |
| **Sala de espera** | `WaitingRoom` | Abre antes da venda; entrar exige conta verificada, e ser chamado exige também a verificação humana | Fila | Ordem de chegada na sala define a posição |
| **Posição** | `QueuePosition` | Lugar na fila, um por conta por sessão (cada CPF tem uma conta só) | Fila | Sobrevive a reconexão e troca de aparelho. O número é dado na chegada ([ADR 6](../adr/0006-ordem-de-chegada.md)) |
| **Posição pendente** | estado `PENDING` | Posição que já tem número, mas ainda espera a verificação humana | Fila | Guarda o lugar, mas não pode ser chamada |
| **Chamada** | `call()` / estado `CALLED` | Momento em que a posição é liberada para comprar; exige presença em até N min | Fila | Ausente: segunda chance (recua uma vez); ausente de novo: descartada |
| **Segunda chance** | `requeue()`; a posição volta a `WAITING`, com `lastChance` | Recuo único de uma posição chamada que não confirmou presença | Fila | — |
| **Posição plausível** | `peopleWithAChance()` | Posição que ainda pode receber vaga: as primeiras da fila, 3 para cada vaga que pode voltar | Fila | As demais recebem "esgotado" e são liberadas |
| **Token de liberação** | `AdmissionToken` | Token assinado (id da conta, sessão, validade) entregue a quem foi chamado | Fila (emite), Inventário (valida) | A reserva sai sempre em nome da conta do token; o Inventário valida localmente ([ADR 14](../adr/0014-token-da-fila-assinado.md)). Vencido, a pessoa pode entrar de novo, no fim da fila |
| **Esgotado** | `SoldOut` | *Calculado*: não há vaga livre nem vaga que possa voltar para aquela posição | Fila, Inventário | "Sem vaga agora" ≠ "sem vaga para sempre" |
| **Reserva** | `Hold` | Retenção de estoque com preço travado e prazo para pagar | Inventário | Pode ser parcial, no numerado e na pista. Criada pelo cliente direto no Inventário |
| **Preço travado** | `LockedPrice` | Preço do lote vigente no momento da reserva | Inventário | Não muda se o lote virar depois |
| **Limites da sessão** | `PurchaseLimits` | Contadores por comprador (≤ N) e slots de titular (≤ 1 por CPF) | Inventário | Invariantes "agora" |
| **Limite por conta** | `PurchaseLimit` | Quantos ingressos uma conta pode ter na sessão, somando reservados e comprados: 6 | Inventário | O pedido que passa do limite é recusado inteiro. Reserva vencida ou liberada deixa de contar |
| **Slot de titular** | `HolderSlot` | A vaga de "1 ingresso por titular por sessão" ocupada por um CPF | Inventário | Toda troca de titular passa por aqui |
| **Comprador** | `Buyer` | Conta verificada que paga o pedido | Checkout, Inventário (limite) | Limite: 6 ingressos por sessão |
| **Titular** | `TicketHolder` | Pessoa (conta verificada) que entra no evento com o ingresso | Titularidade, Inventário (limite), Check-in | Limite: 1 por sessão. Pode ser diferente do comprador |
| **Pedido** | `Order` | Registro da compra e do pagamento; agrupa ingressos | Checkout | Arrependimento cancela o pedido inteiro |
| **Ingresso** | `Ticket` | Direito nominal de entrar numa sessão | Titularidade | Ciclo: aguardando aceite → ativo → transferido (≤ 1×) → utilizado |
| **Aceite** | `accept()` | Titular indicado confirma o ingresso na própria conta | Titularidade | Até o corte; sem aceite no corte, o ingresso fica sem titular |
| **Redirecionar** | `redirect()` | Comprador troca o titular indicado **antes** do aceite | Titularidade | Não consome a transferência |
| **Transferência** | `Transfer` | Troca de titular após o aceite; gratuita, 1 vez por ingresso | Titularidade (com comando no Inventário) | Revenda oficial fica para depois |
| **Corte de transferência** | `TransferCutoff` | Momento (X h antes dos portões) em que a titularidade congela | Titularidade, Check-in | Depois do corte, vale a lista congelada nos leitores |
| **Lista congelada** | `FrozenEntryList` | Ingressos e titulares válidos de uma sessão no momento do corte | Check-in | Base da validação offline |
| **Cancelamento de evento** | `EventCancellation` | Produtor cancela; a plataforma estorna todos | Catálogo → Checkout, Repasse | Plataforma assume o estorno |
| **Arrependimento** | `CoolingOffCancellation` | Direito do consumidor (CDC art. 49): estorno total do pedido; vagas voltam ao estoque | Checkout → Inventário | **Não** é revenda; prazo a confirmar |
| **Adiamento** | `Postponement` | Ingresso vale na nova data; titular pode pedir reembolso | Catálogo → Checkout | Prazo do reembolso em aberto |
| **Reabertura** | `SaleReopening` | Venda anunciada, com nova sala de espera, das vagas devolvidas depois que a sessão esgotou e a fila acabou | Fila, Inventário | Se a venda ainda está aberta, a vaga só volta ao estoque |
| **Mudança emergencial** | `EmergencySeatRemoval` | Retirada de assentos vendidos por segurança | Catálogo → Titularidade | Titular afetado escolhe realocação ou estorno, com prazo |
| **Organização produtora** | `Organization` | Empresa produtora com membros e papéis (admin, operador, financeiro, portaria) | Organizações e acesso | Isolamento total entre organizações |
| **Aprovação** | `EventApproval` | Análise da plataforma antes de a venda poder ser agendada | Catálogo | Obrigatória para todo evento no v1 |
| **Repasse** | `Payout` | Pagamento ao produtor, antecipado em parcelas | Repasse | Comissão descontada do produtor |
| **Retenção** | `WithheldAmount` | Parte do vendido que não é antecipada | Repasse | Invariante: retido ≥ exposição ao arrependimento |
| **Garantia** | `Guarantee` | Seguro ou fiança que permite antecipar acima da retenção mínima | Repasse | Registrada no sistema; cobrança fora dele |
| **Saúde do PSP** | `PspHealth` | Sinal publicado pelo Pagamento (circuit breaker aberto ou fechado) | Pagamento → Fila | A Fila pausa as chamadas quando o PSP está fora |
| **CPF verificado** | `VerifiedCpf` | CPF validado no cadastro, guardado cifrado, com um código à parte para busca | Identidade | Não sai da Identidade: os outros contextos usam o id da conta ([ADR 8](../adr/0008-identidade-cpf-verificado.md)) |
| **Dinheiro** | `Money` | Valor monetário (nunca `double`) | Todos | — |
