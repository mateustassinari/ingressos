# ADR 15: OpenTelemetry nos serviços, com o Grafana numa imagem só na máquina

**Status:** Aceita em 28/12/2026.

## Contexto

Uma compra passa pela Fila, pelo Inventário, pelo principal, pelo PSP, pelo Redpanda e pela Notificação. Quando ela demora ou falha, descobrir onde exige abrir o registro de cada serviço e comparar horários. É preciso ver o caminho de uma compra, os números da venda e ser avisado quando algo sai do normal.

Características que pesam na escolha:

- **Onde os dados serão guardados na nuvem ainda não está decidido.** Trocar o destino não pode exigir mudar os serviços.
- **A máquina de desenvolvimento tem pouca memória.**
- **Os serviços lidam com CPF, senha e tokens.** O que sai deles para uma tela compartilhada precisa de regra.
- **Um defeito na observabilidade não pode derrubar a venda.**

## Decisão

**Os serviços enviam rastros, métricas e registros em OpenTelemetry (OTLP), pelo starter oficial do Spring Boot. Na máquina, tudo chega à imagem `grafana/otel-lgtm`**, com versão fixada e ligada só quando pedida.

- **Nomes no padrão OpenTelemetry** (`http.server.request.duration`, em segundos), e não os antigos do Micrometer.
- **O envio nasce desligado.** `TELEMETRY_ENABLED=true` liga, e `OTLP_ENDPOINT` diz para onde.
- **O que nunca sai do serviço:** CPF, nome, e-mail, senha e token. O id da conta pode aparecer em rastros e registros.
- **Métrica não leva id nenhum.** Cada valor diferente cria uma série nova: um id por comprador esgotaria a memória de quem guarda.
- **Na máquina, todos os pedidos geram rastro.** Em carga, `TRACING_SAMPLING` guarda só uma parte.

## Alternativas consideradas

**Agente Java do OpenTelemetry.** Pega mais coisas sem mudar o código, como cada consulta ao banco. Mas altera as classes enquanto o serviço carrega, o que pesa na subida, e o que ele faz não aparece no código nem nos testes.

**Um container para cada parte (Collector, Tempo, Prometheus, Loki e Grafana).** Mais perto de produção e com controle de cada versão. São cinco configurações para manter antes do primeiro rastro. Como os serviços só conhecem o OTLP, a troca é possível depois sem mexer neles.

**Só registros em texto, com um número de correlação.** Nenhuma ferramenta nova. Mostra que a compra passou por um serviço, mas não quanto tempo ficou em cada parte, nem avisa quando a venda piora.

## Consequências

Positivas:

- O destino dos dados muda por configuração, na máquina ou na nuvem.
- A mesma estrutura serve a outros projetos que falem OTLP.
- Com o Grafana parado, os serviços seguem atendendo: o envio é feito à parte, e o que não coube é descartado.

Negativas e limites aceitos:

- **A imagem é de desenvolvimento, não de produção.** O destino na nuvem é outra decisão.
- **Ela ocupa 3,8 GB em disco e cerca de 0,5 GB de memória.** Por isso, só sobe quando pedida.
- **Consultas ao banco não aparecem no rastro** só com o starter.
- **Sem o destino no ar e com o envio ligado, cada tentativa vira um erro no registro do serviço.**
