# ADR 12: Redpanda para eventos e SQS para tarefas

**Status:** Aceita em 12/12/2026

## Contexto

Os serviços trocam dois tipos de mensagem, com necessidades diferentes:

| | Evento de domínio | Tarefa de trabalho |
| --- | --- | --- |
| Exemplo | `HoldExpired`: a reserva venceu | Enviar o e-mail de confirmação de um pedido |
| Quem lê | Vários consumidores, cada um no seu ritmo | Um trabalhador, que executa uma vez |
| Ordem | Importa por chave: os eventos de uma sessão chegam na ordem em que aconteceram | Não importa |
| Histórico | Fica guardado; um consumidor novo lê desde o começo, e um erro pode ser corrigido reprocessando | Não existe: executou, acabou |

O primeiro caso é um **stream**; o segundo, uma **fila**.

Características que pesam na escolha:

- **O evento não pode se perder nem sair sem o dado.** Se o serviço grava a reserva e cai antes de publicar o evento, ou publica e depois desfaz a transação, o resto do sistema fica com uma versão errada dos fatos.
- **A máquina de desenvolvimento tem pouca memória.** O ambiente local sobe banco, broker, emulador da AWS e os serviços ao mesmo tempo.
- **Custo na nuvem.** O ambiente da AWS sobe só durante os testes; um serviço gerenciado cobrado por hora, mesmo parado, pesa no orçamento.
- **Cada linha precisa ser explicável.** O caminho do evento faz parte do núcleo, e o mecanismo precisa ser simples de testar.

## Decisão

**Eventos de domínio passam pelo Redpanda, com a API do Kafka. Tarefas de trabalho passam pelo SQS. O evento sai do banco por um outbox lido por consulta.**

- **Redpanda para eventos.** O código usa o cliente Kafka padrão e o Spring for Apache Kafka, sem nada específico do Redpanda; trocar para um Kafka é configuração. Versão fixada na linha 26.2.
- **SQS para tarefas,** com retry e DLQ nativos. Localmente, roda no LocalStack. Hoje a única usuária é a Notificação: ela lê os eventos do Redpanda, decide quais viram e-mail e coloca cada envio na própria fila. Os outros contextos não sabem de e-mail.
- **Outbox.** O serviço grava o dado e o evento na mesma transação, numa tabela `outbox`. Um publicador consulta a tabela em intervalos curtos, envia os eventos ainda não publicados e os marca como publicados.
- **Entrega pelo menos uma vez.** Se o publicador cair depois de enviar e antes de marcar, o evento sai de novo. Todo consumidor é idempotente: guarda o id dos eventos já processados e ignora a repetição.
- **Formato:** JSON, com o tipo e a versão do evento no cabeçalho da mensagem. Sem registro de schemas por enquanto.
- **Tópicos:** um por contexto (`inventory.events`, `catalog.events`), com o tipo no cabeçalho. A chave é a indicada em [`eventos.md`](../domain/eventos.md), em geral o id da sessão, para que os eventos de uma sessão cheguem em ordem.
- **Falhas no consumo:** depois de algumas tentativas, a mensagem vai para um tópico de DLQ, e o consumidor segue para as próximas.

## Alternativas consideradas

**Apache Kafka no lugar do Redpanda.** É o padrão do mercado, com licença Apache 2.0. O código seria idêntico; o custo é uma JVM a mais no ambiente local, que já é o recurso mais escasso. Continua a um passo de distância: é trocar o endereço do servidor.

**Redpanda para tudo, com as tarefas em tópicos.** Um sistema a menos para operar. Mas retry com espera e DLQ por mensagem, que a fila dá pronto, teriam de ser montados sobre o stream, e a diferença entre stream e fila deixaria de aparecer no sistema.

**SQS para tudo, com SNS distribuindo os eventos.** Um provedor só, gerenciado. Mas não há histórico para reprocessar, e a ordem por chave só existe nas filas FIFO, com limite de vazão.

**Outbox lido por CDC (Debezium).** Publica quase na hora, lendo o log de alterações do Postgres. Exige o Kafka Connect, outra JVM, e configuração de replicação no banco, e o teste precisa de todas essas peças. Fica como evolução se a latência medida do publicador por consulta não bastar.

**Avro ou Protobuf com registro de schemas.** O contrato de cada evento seria verificado na publicação. Para poucos eventos, todos produzidos e consumidos dentro do próprio sistema, o custo de mais uma peça não se paga agora.

## Consequências

Positivas:

- Um evento só existe se o dado que ele descreve foi gravado, e não se perde se o broker cair.
- A diferença entre stream e fila fica visível num lugar só, na Notificação.
- O ambiente local cabe na máquina, e o da nuvem sobe o Redpanda como um container comum, só durante o teste.

Negativas e limites aceitos:

- **Dois sistemas de mensageria** para entender, configurar e monitorar.
- **Latência do publicador por consulta:** um evento pode levar até um intervalo de consulta para sair.
- **Mensagens repetidas** chegam aos consumidores, e cada um precisa tratar a repetição.
- **O Redpanda não é o Kafka.** Diferenças de comportamento fora da API, como ajustes de desempenho e ferramentas de operação, não se transferem de um para o outro.
- **Licença BSL do Redpanda:** permite este uso, mas não é open source no sentido estrito.
- **JSON sem schema verificado:** mudar um evento exige cuidado manual com a versão no cabeçalho.
