# Ingressos

[![CI](https://github.com/mateustassinari/ingressos/actions/workflows/ci.yml/badge.svg)](https://github.com/mateustassinari/ingressos/actions/workflows/ci.yml)

Plataforma de venda de ingressos para eventos de alta demanda, construída para concorrência, consistência e sistemas distribuídos em Java.

> **Status:** fundação pronta. Uma compra atravessa o sistema inteiro: o catálogo publica a sessão, o Inventário monta o estoque e reserva os assentos, o Checkout cobra no PSP, o webhook confirma, os assentos são vendidos e a Notificação envia o e-mail. A sala de espera (`queue`) ainda é só um esqueleto.

## O problema

Abre a venda de um show grande e milhares de pessoas entram ao mesmo tempo. O site cai, o mesmo assento aparece para duas pessoas e robôs compram tudo em segundos.

O mesmo padrão aparece em agendas de serviços públicos, em vagas de matrícula e em promoções relâmpago no varejo: um recurso escasso, liberado de uma vez para muita gente, com robôs competindo com pessoas. A venda de ingressos foi escolhida porque junta esse pico com pagamento e reembolso, que é onde a consistência fica mais difícil.

## Serviços

| Serviço | Porta | O que faz |
| --- | --- | --- |
| `principal` | 8080 | Monolito modular: catálogo, checkout (pedido e saga) e pagamento (PSP e webhook) |
| `inventory` | 8081 | Estoque e reserva de assentos, sem assento duplicado |
| `notification` | 8082 | Lê os eventos e envia os e-mails por uma fila de trabalho (em Kotlin) |
| `fake-psp` | 8090 | Meio de pagamento falso: aprova, recusa, demora ou perde o webhook |
| `queue` | — | Sala de espera (esqueleto) |

Os serviços trocam eventos pelo Redpanda, com outbox ([ADR 12](docs/adr/0012-redpanda-eventos-sqs-tarefas.md)), e a Notificação usa o SQS como fila, emulado localmente pelo ElasticMQ ([ADR 13](docs/adr/0013-elasticmq-sqs-local.md)).

## Como rodar

Precisa de JDK 25 (se a máquina não tiver, o Gradle baixa) e de Docker para os testes de integração.

| Comando | O que faz |
| --- | --- |
| `./gradlew test` | Testes rápidos: sem Docker nem Spring. Recompilando tudo, levou 47 s na máquina de desenvolvimento (WSL, 2 workers do Gradle) |
| `./gradlew build` | Tudo: testes rápidos, testes de integração com Testcontainers, regras de arquitetura e os jars |

Para subir o sistema inteiro na máquina:

```bash
docker compose -f infra/compose.yaml up -d   # Postgres (5433), Redpanda (19092) e ElasticMQ (9324)
./gradlew bootJar                            # gera um jar por serviço
java -jar services/principal/build/libs/principal.jar --spring.profiles.active=dev   # um terminal por serviço, com o JDK 25
java -jar services/inventory/build/libs/inventory.jar
java -jar services/fake-psp/build/libs/fake-psp.jar --spring.profiles.active=dev
java -jar services/notification/build/libs/notification.jar
```

Para comparar a reserva correta com a ingênua, que duplica assentos, suba uma segunda instalação do Inventário. Ela fica na 8083, recebe as mesmas sessões, guarda o estoque no schema `naive` e não publica eventos:

```bash
java -jar services/inventory/build/libs/inventory.jar --spring.profiles.active=naive
```

O mapa de assentos de uma sessão, com o estado de cada assento e o lote vigente, fica em `GET /event-days/{id}/seat-map`, nas duas instalações.

O perfil `dev` dá ao principal e ao PSP falso o mesmo segredo do webhook. Fora da máquina local, o segredo vem da variável `PSP_WEBHOOK_SECRET`, e sem ela os dois não sobem.

A API do principal fica em `localhost:8080`, com a documentação interativa em [`/swagger-ui.html`](http://localhost:8080/swagger-ui.html).

## Documentação

- [Plano de domínio](docs/domain-design.md): resultado da modelagem DDD (linguagem, contextos, agregados, fluxos e trade-offs).
- [`docs/domain/`](docs/domain/): glossário, mapa de contextos e eventos (em construção).
- [`docs/adr/`](docs/adr/): decisões de arquitetura.
- [`AGENTS.md`](AGENTS.md): instruções para agentes de código (como rodar, onde fica cada coisa, o que é proibido).
