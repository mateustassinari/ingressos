# Mapa de contextos

![Mapa de contextos](context-map.png)

| Contexto | Módulo no código | Onde roda | Subdomínio | Dono do dado |
| --- | --- | --- | --- | --- |
| **Fila** | `queue` | Serviço próprio | Core | Posições e tokens |
| **Inventário** | `inventory` | Serviço próprio | Core | Estoque, reservas, limites por CPF |
| **Catálogo** | `catalog` | Principal | Supporting | Configuração comercial: eventos, sessões, setores, mapa, lotes |
| **Checkout** | `checkout` | Principal, pronto para extrair | Supporting | Pedidos |
| **Pagamento** | `payment-adapter` | Principal | Supporting (integração) | Transações no PSP |
| **Titularidade** | `ticketing` | Principal | Supporting | Ingressos |
| **Check-in** | `checkin` | Principal | Supporting | Entradas |
| **Repasse** | `payout` | Principal | Supporting | Saldos do produtor |
| **Identidade** | `identity` | Principal | Generic | Contas |
| **Organizações e acesso** | `access` | Principal | Generic | Permissões |
| **Suporte** | `support` | Principal (só leitura) | Generic | Nenhum (projeções) |
| **Notificação** | `notification` | Serviço em Kotlin | Generic | — |

Sistemas externos: **PSP** (falso, lento e instável de propósito), **verificação humana** (tipo Turnstile) e **verificação de CPF** (tipo Serpro, só fake).

## Relações

| De → Para | Tipo | Como se integram | Síncrono? | Por quê |
| --- | --- | --- | --- | --- |
| Catálogo → Inventário, Fila | Published language | Evento `SessaoPublicada` com snapshot de setores, mapa e lotes, via outbox | Não | Inventário e Fila **não consultam** o Catálogo no pico; a configuração congela quando a venda é agendada |
| Fila → Cliente → Inventário | Open host service | Token de liberação **assinado** (CPF, sessão, validade); o cliente o apresenta ao Inventário, que valida localmente | — | Sem chamada entre serviços no caminho quente; token não transferível é parte do anti-bot |
| Cliente → Inventário | Open host service | `Reservar(token, itens, titulares)` | Sim | O principal fica fora da disputa; a expiração limpa as reservas que nunca viram pedido |
| Inventário → Fila | Projeção por evento | `ReservaExpirada`, `ReservaLiberada`, `VagasDevolvidas`, `SetorEsgotou` → Fila recalcula as posições plausíveis | Não | "Esgotado" é calculado com consistência eventual (segundos) |
| Pagamento → Fila | Evento | `SaudePspMudou` | Não | Pausar as chamadas quando o PSP cai |
| Checkout → Inventário | Customer/supplier | Iniciar confirmação, confirmar, liberar, a partir de uma reserva existente, com Idempotency-Key | Sim | Saga orquestrada pelo Checkout (ADR-003); Inventário é o dono dos invariantes |
| Checkout → Pagamento → PSP | Customer/supplier + **ACL** | Cobrar e estornar; o modelo do PSP não vaza para o Checkout | Sim (com webhook de volta) | PSP instável e trocável; webhook com assinatura |
| Titularidade → Inventário | Customer/supplier | Comando "trocar titular do slot" | Sim | Titular ≤ 1 por sessão é invariante "agora"; transferência é rara e fora do pico (ADR-005) |
| Titularidade → Check-in | Snapshot no corte | Lista congelada e chaves do QR dinâmico | Não | Leitores offline; depois do corte, a lista não muda |
| Catálogo → Checkout, Titularidade | Evento | Cancelamento, adiamento, assentos removidos | Não | Efeitos em massa, idempotentes e retomáveis |
| Checkout → Repasse | Evento | `PedidoPago`, `Estorno` | Não | Saldo do produtor atualizado com consistência eventual |
| Identidade → Verificação de CPF, Fila → Verificação humana | ACL | Portas `VerificacaoIdentidadePort` e `VerificacaoHumanaPort`, com fake nos testes | Sim (fora do pico, no cadastro e na entrada da sala) | Fornecedores trocáveis |
| Todos → Notificação | Evento (Redpanda) | A Notificação consome os eventos, decide quais viram e-mail e enfileira o envio no SQS, que é a fila de trabalho dela | Não | Pode atrasar; nunca bloqueia o core. Os outros contextos não sabem de e-mail |
| Pagamento → Checkout | Porta interna | Webhook do PSP confirma ou recusa; o Pagamento avisa o Checkout por interface, dentro do principal | Sim (mesmo processo) | Vira evento só se o `checkout` for extraído |

## Consistência

- **Forte:** dentro do Inventário (assento único, capacidade, limites por CPF, virada do lote) e do Repasse (retido ≥ exposição ao arrependimento).
- **Eventual (segundos):** projeção de "esgotado" na Fila, notificações, suporte e saldo do Repasse a partir das vendas.
