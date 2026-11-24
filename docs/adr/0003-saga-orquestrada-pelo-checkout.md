# ADR 3: Saga orquestrada pelo Checkout, a partir de uma reserva existente

**Status:** Aceita em 24/11/2026

## Contexto

Depois de reservar, o comprador precisa pagar, e só então os assentos viram venda. Essa sequência envolve três partes que não compartilham banco: o Inventário (dono da reserva), o Checkout (dono do pedido) e o PSP, o provedor de pagamento externo. Não existe uma transação única que cubra as três.

Características que pesam na escolha:

- **O PSP é lento e instável.** Ele pode demorar, cair, responder duas vezes ou confirmar por webhook minutos depois da cobrança.
- **Quem pagou não pode perder o lugar.** Uma falha do banco ou do PSP não pode tirar do comprador os assentos que ele já pagou.
- **Quem não pagou não pode prender estoque para sempre.** No pico, cada assento parado é uma venda a menos.
- **A reserva já acontece fora do Checkout.** O comprador reserva direto no Inventário com o token da fila; o Checkout entra depois, com uma reserva que já existe. Assim, o módulo principal fica fora do momento de maior disputa.
- **O Checkout é um módulo pronto para ser extraído.** Ele conversa com os outros módulos só por portas ou eventos, nunca por acesso direto ao código ou ao banco deles.

## Decisão

**O pagamento é uma saga orquestrada pelo Checkout, que começa a partir de uma reserva ativa.**

O Checkout guarda o estado da saga e conduz cada passo:

1. O comprador pede para pagar a reserva. O Checkout cria o pedido.
2. O Checkout pede ao Inventário para **iniciar a confirmação** da reserva. A partir daí, ela não expira no prazo normal: passa a valer um **prazo longo** (por exemplo, 2 horas) para o pagamento ser resolvido.
3. O Checkout pede ao Pagamento para cobrar. O Pagamento fala com o PSP por uma camada anticorrupção, e o modelo do PSP não vaza para o Checkout.
4. O resultado chega pela resposta do PSP ou por webhook assinado; se nenhum dos dois chegar, o Pagamento consulta o PSP. O Pagamento avisa o Checkout por uma porta interna.
5. **Pagamento aprovado:** o Checkout confirma a reserva no Inventário, os assentos viram venda e o pedido é pago (`OrderPaid`).
6. **Pagamento recusado:** o Checkout manda o Inventário liberar a reserva (`HoldReleased`, motivo `PAYMENT_FAILED`), e o pedido é encerrado sem pagamento.

Regras que valem para toda a saga:

- **Toda chamada leva Idempotency-Key**, inclusive a cobrança no PSP. Repetir um passo nunca cobra nem confirma duas vezes.
- **O webhook é verificado pela assinatura e tratado de forma idempotente:** a mesma notificação recebida duas vezes produz um efeito só.
- **O estado da saga é salvo a cada passo**, junto com os eventos a publicar (outbox). Se o Checkout cair no meio, ele retoma do último passo salvo.
- **Confirmação que chega depois do prazo longo vira estorno automático**, com aviso ao comprador. Nesse ponto a reserva já expirou e os assentos podem ter sido vendidos a outra pessoa. A mesma regra cobre a corrida em que o pagamento é aprovado no instante em que a reserva expira: o Inventário recusa a confirmação, e o Checkout estorna.
- **Com o PSP fora do ar, a fila para de chamar novos compradores.** É a forma de limitar o estoque preso em reservas aguardando pagamento. A regra é da Fila e tem um ADR próprio (ADR 10).

## Alternativas consideradas

**Saga por coreografia.** Cada parte reagiria a eventos da outra: a reserva aguardando confirmação dispararia a cobrança, a cobrança aprovada dispararia a confirmação. Os contextos ficam desacoplados, mas o fluxo fica espalhado em vários consumidores, sem um lugar onde se veja a sequência inteira. Prazos e compensações não teriam dono, e depurar um pedido travado exigiria juntar eventos de vários serviços.

**O Checkout faz a reserva.** A saga começaria reservando os assentos. O fluxo ficaria todo num lugar, mas cada tentativa de reserva do pico passaria pelo módulo principal, que teria de aguentar a mesma carga do Inventário, e uma lentidão no principal derrubaria também a venda.

**Transação distribuída (two-phase commit).** Daria atomicidade de verdade, mas o PSP não participa desse protocolo, e os recursos ficariam bloqueados enquanto se espera o participante mais lento, justamente no pico.

**Tudo numa requisição só.** Confirmar, cobrar e esperar o PSP dentro da mesma chamada do comprador. É o mais simples de escrever, mas o PSP lento seguraria a requisição, e o webhook chegaria depois de qualquer jeito: a assincronia continuaria existindo, só que escondida.

**A reserva expira no prazo normal mesmo com pagamento em curso, com estorno se o pagamento chegar depois.** Libera o estoque mais cedo, mas faz o comprador perder o lugar por uma demora que não é dele.

**Confirmar a venda tardia se a vaga ainda existir.** Seria melhor para o comprador cujo pagamento chegou depois do prazo longo, mas reabriria a disputa por assento fora da fila e deixaria em aberto qual preço vale, o do lote antigo ou o do atual.

## Consequências

Positivas:

- A sequência inteira do pagamento fica num lugar só, fácil de ler, testar e acompanhar num trace.
- Prazos e compensações têm um dono claro.
- O comprador que pagou nunca perde o lugar por instabilidade do PSP, e o que não pagou não prende estoque além do prazo.
- O principal fica fora do pico: a saga só começa depois que a reserva já existe.

Negativas e limites aceitos:

- **O Checkout conhece todos os passos.** Uma mudança no fluxo de pagamento passa por ele.
- **Com o PSP fora do ar, reservas aguardando pagamento seguram estoque** por até o prazo longo. A pausa da fila limita quantas reservas novas entram nesse estado, mas não libera as que já estão nele.
- **A saga atravessa a rede.** O Checkout roda no principal e o Inventário em serviço próprio: toda chamada entre eles precisa de timeout, nova tentativa com Idempotency-Key e compensação.
- **A reserva sem pedido é limpa pela expiração.** Se o comprador reserva e nunca pede para pagar, nenhuma saga começa; os assentos voltam ao estoque quando o prazo normal da reserva vence.
- **Estorno automático pode frustrar quem pagou tarde.** O comprador recebe o dinheiro de volta, mas não o ingresso.
