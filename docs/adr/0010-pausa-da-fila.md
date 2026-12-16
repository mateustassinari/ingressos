# ADR 10: Pausa da fila quando o PSP cai

**Status:** Aceita em 16/12/2026

## Contexto

Uma reserva com pagamento em andamento só vence no prazo longo, de horas ([ADR 3](0003-saga-orquestrada-pelo-checkout.md)). Com o PSP fora do ar, cada pessoa nova que a fila chama pode prender mais assentos sem conseguir pagar. O ADR 3 já diz que, nesse caso, a fila para de chamar. Falta decidir como ela fica sabendo, o que exatamente para e como volta.

Características que pesam na escolha:

- **Quanto mais demora a pausa, mais estoque fica preso.**
- **Alarme falso também custa:** parar a fila por uma falha de dois segundos irrita todo mundo que está esperando.
- **A Fila não chama outros serviços no caminho da venda.**
- **Um circuito aberto não percebe sozinho que o PSP voltou.** Ele só descobre quando alguém tenta cobrar, e com a fila pausada pode não haver ninguém tentando. Sem cuidado, a fila ficaria parada para sempre.

## Decisão

**O Pagamento detecta a queda com um circuit breaker e avisa a Fila por evento. A Fila para só de chamar novas pessoas e volta aos poucos.**

Detectar e avisar:

1. O circuit breaker envolve as chamadas ao PSP e abre pela proporção de falhas numa janela, nunca por uma falha isolada.
2. Ao abrir ou fechar, o Pagamento publica `PspHealthChanged` pelo outbox.
3. **Com o circuito aberto, o Pagamento testa o PSP a cada poucos segundos**, com uma consulta que não cobra ninguém. Ele só fecha o circuito depois de algumas respostas boas.

Pausar:

4. **Para só a chamada de novas pessoas.** A sala continua aberta, as posições ficam guardadas, e quem já recebeu o token segue até o fim.
5. Quem foi chamado e ainda não confirmou presença tem o prazo congelado durante a pausa.
6. A pausa fica gravada no banco da Fila: se ela reiniciar, continua pausada.

Voltar:

7. **A fila volta em rampa:** começa com uma fração da vazão e sobe até a normal. Um PSP que acabou de voltar já recebe as cobranças paradas.

O circuit breaker é o do Resilience4j, só o módulo `resilience4j-circuitbreaker`. A janela, a proporção de falhas, o intervalo do teste e os degraus da rampa são configuração, a definir com teste.

## Alternativas consideradas

**A Fila consulta a saúde do PSP.** A resposta é atual, mas liga a Fila a outro serviço durante a venda, e responder a uma consulta não significa estar cobrando.

**Um teto de reservas aguardando pagamento.** A Fila só chama alguém se o número estiver abaixo do teto. Cobre também o PSP lento, e a volta é automática. Mas o teto precisa ser medido, e a fila desaceleraria sem um motivo claro para mostrar ao comprador. É a evolução prevista: entra se o teste de falhas mostrar estoque preso com o PSP lento.

**Pausa manual pelo operador.** Lenta demais para ser a única defesa.

**Não pausar.** A fila seguiria andando, e cada pessoa chamada prenderia assentos sem poder pagar.

**Voltar com a vazão cheia.** Mais simples, mas as cobranças paradas e as novas chegariam juntas a um PSP recém-recuperado.

**Circuit breaker feito à mão.** Evitaria uma dependência, mas é fácil de errar sob concorrência.

## Consequências

Positivas:

- O estoque preso para de crescer pouco depois de a queda ser detectada.
- Quem espera não perde o lugar, e a tela pode explicar o motivo: o pagamento está instável.
- A volta não depende de um comprador tentar pagar.

Negativas e limites aceitos:

- **PSP lento não pausa a fila.** Se ele aceita a cobrança e demora a decidir, o circuit breaker vê sucesso.
- **O principal fora do ar também não pausa,** porque é ele que avisaria. Nesse caso ninguém consegue começar a pagar, e as reservas novas vencem no prazo normal.
- **Há uma janela entre a queda e a pausa.** Quem for chamado nela ainda pode prender assentos.
- **O evento de saúde passa pelo outbox e pelo broker.** Se a mensageria atrasar, a pausa atrasa junto.
