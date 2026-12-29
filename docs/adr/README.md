# Decisões de arquitetura

Cada decisão importante fica registrada num ADR (*Architecture Decision Record*): o contexto, a decisão, as alternativas consideradas e as consequências. Um ADR aceito não é editado depois; se a decisão mudar, um ADR novo substitui o antigo.

| Nº | Decisão | Status | Data |
| --- | --- | --- | --- |
| 1 | [Domínio de ingressos multi-produtor, com o pico como core](0001-dominio-ingressos-multiprodutor.md) | Aceita | 24/11/2026 |
| 2 | [Reserva por assento, com resultado parcial](0002-reserva-por-assento.md) | Aceita | 24/11/2026 |
| 3 | [Saga orquestrada pelo Checkout, a partir de uma reserva existente](0003-saga-orquestrada-pelo-checkout.md) | Aceita | 24/11/2026 |
| 4 | Como garantir as invariantes da reserva no Inventário (Postgres, Redis ou lock), decidido com testes de carga | Prevista | — |
| 5 | Troca de titular síncrona no Inventário, fora do pico | Prevista | — |
| 6 | [Ordem de chegada na sala de espera](0006-ordem-de-chegada.md) | Aceita | 16/12/2026 |
| 7 | [Verificação humana comprada, com posição pendente na falha](0007-verificacao-humana-comprada.md) | Aceita | 16/12/2026 |
| 8 | [Conta com CPF verificado, e só o id da conta circula](0008-identidade-cpf-verificado.md) | Aceita | 21/12/2026 |
| 9 | Revenda oficial como evolução | Prevista | — |
| 10 | [Pausa da fila quando o PSP cai](0010-pausa-da-fila.md) | Aceita | 16/12/2026 |
| 11 | [Spring Boot 4.2, com a versão num lugar só](0011-spring-boot-4-2.md) | Aceita | 28/11/2026 |
| 12 | [Redpanda para eventos e SQS para tarefas](0012-redpanda-eventos-sqs-tarefas.md) | Aceita | 12/12/2026 |
| 13 | [ElasticMQ como SQS local](0013-elasticmq-sqs-local.md) | Aceita | 14/12/2026 |
| 14 | [Token da fila assinado com par de chaves](0014-token-da-fila-assinado.md) | Aceita | 21/12/2026 |
| 15 | [OpenTelemetry nos serviços, com o Grafana numa imagem só na máquina](0015-observabilidade-opentelemetry.md) | Aceita | 28/12/2026 |
| 16 | [Metas de serviço, com alerta pela velocidade do gasto da margem](0016-metas-de-servico.md) | Aceita | 29/12/2026 |
