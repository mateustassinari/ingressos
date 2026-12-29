# ADR 16: Metas de serviço, com alerta pela velocidade do gasto da margem

**Status:** Aceita em 29/12/2026.

## Contexto

Os serviços já enviam rastros, métricas e registros ([ADR 15](0015-observabilidade-opentelemetry.md)). Falta dizer quando a venda está ruim. Avisar a cada erro cansa quem recebe, e depois de alguns alarmes falsos ninguém olha mais. Avisar pela média do dia chega tarde: uma venda se decide em minutos.

## Decisão

**Três metas, medidas pelo que o comprador percebe:**

| Parte | Meta |
| --- | --- |
| Fila | 99,9% das entradas sem erro nosso |
| Reserva | 99% respondidas em até 500 ms |
| Compra | 99,5% dos pedidos com resultado, pago ou não pago, em até 1 minuto |

O que falta para 100% é a margem de erro, contada em 30 dias. Nenhuma meta é 100%: o PSP e a rede falham, e prometer o impossível faria todo alerta ser ignorado.

O que conta:

- **Assento já vendido não é erro.** Quem recebe "não há mais lugar" em até 500 ms foi bem atendido. O mesmo vale para o limite de ingressos por conta.
- **Pagamento recusado também não é erro.** A promessa da compra é dizer o resultado.
- **Pedido malformado, sem login ou acima do limite de pedidos não entra na conta,** nem a favor nem contra. Um robô não pode melhorar nem piorar o número.
- **Cada pedido de compra é avaliado uma vez.** Com resultado no prazo, cumpriu. Ao passar de 1 minuto sem resultado, falhou, mesmo que ainda não tenha terminado. Medir só os que terminaram esconderia a queda do PSP, quando nenhum termina.

**O alerta olha a velocidade em que a margem é gasta**, em dois períodos ao mesmo tempo:

| Alerta | Velocidade | Períodos |
| --- | --- | --- |
| Urgente | 14,4 vezes a prevista | 1 hora e 5 minutos |
| Atenção | 6 vezes a prevista | 6 horas e 30 minutos |

- O período longo mostra que o problema é de verdade; o curto faz o alerta apagar depois que ele acaba.
- **Com menos de 10 casos ou de 3 falhas no período longo, não há alerta.** Com pouco movimento, um erro isolado já passaria do limite: 1 em 60 entradas gasta a margem da Fila 17 vezes mais rápido que o previsto.
- **O alerta da compra fica aceso enquanto houver pedido atrasado sem resultado.** Com o PSP fora do ar, a Fila para de chamar ([ADR 10](0010-pausa-da-fila.md)) e não há pedidos novos: o período curto ficaria vazio, e o alerta apagaria com o problema ainda ali.

**A queda do PSP tem um alerta direto**, "Venda parada", que não depende da margem. A Fila para de chamar em segundos, e poucos pedidos chegam a atrasar: num teste, 6 de 114, pouco para o alerta urgente. As metas medem o que o comprador sofreu; este alerta avisa que a venda parou.

As regras e o painel ficam em arquivos do repositório. Por enquanto, o aviso aparece só na tela do Grafana.

## Alternativas consideradas

**Um alerta por erro, ou por número de erros.** Simples, mas o mesmo número é grave de madrugada e normal no pico.

**Um limite de proporção num período só.** Com um período curto, qualquer oscilação dispara. Com um longo, o alerta demora a disparar e continua aceso muito depois de o problema acabar.

**Medir a compra só pelos pedidos terminados.** Não exigiria guardar nada no banco, mas a meta pareceria cumprida justamente com o PSP fora do ar.

**Mandar o aviso por e-mail ou Slack.** Necessário com gente de plantão. Hoje exigiria guardar um segredo para ninguém ler.

## Consequências

Positivas:

- A mesma conta serve para as três partes, e dá para explicar um alerta com um número.
- O pedido parado aparece, e não só o lento.

Negativas e limites aceitos:

- **As metas da Fila e da reserva são medidas dentro do serviço.** Se ele cair inteiro, não responde nem mede: essa falha só aparece no balanceador, que ainda não existe.
- **Numa queda longa do PSP, os alertas da compra apagam antes da volta,** quando os últimos pedidos saem do período longo. O de venda parada continua aceso.
- **Nos primeiros 2 minutos do Grafana ligado, a conta exagera,** porque o Prometheus tem poucos valores: num teste, 2 falhas contaram como 3.
- **Os primeiros erros de um serviço recém-ligado podem não ser contados,** até 10 segundos deles: o Prometheus precisa de um valor anterior para comparar.
- **Na máquina, os dados somem com o container do Grafana.** A margem de 30 dias vale para o que houver.
- **Os valores são de partida.** O teste de carga pode mostrar que a meta da reserva precisa mudar.
