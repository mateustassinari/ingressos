# Ingressos

Plataforma de venda de ingressos para eventos de alta demanda, construída para concorrência, consistência e sistemas distribuídos em Java.

> **Status:** fundação. Domínio modelado; esqueleto do build com os serviços `queue`, `inventory` e `principal`.

## O problema

Abre a venda de um show grande e milhares de pessoas entram ao mesmo tempo. O site cai, o mesmo assento aparece para duas pessoas e robôs compram tudo em segundos.

O mesmo padrão aparece em agendas de serviços públicos, em vagas de matrícula e em promoções relâmpago no varejo: um recurso escasso, liberado de uma vez para muita gente, com robôs competindo com pessoas. A venda de ingressos foi escolhida porque junta esse pico com pagamento e reembolso, que é onde a consistência fica mais difícil.

## Como rodar

Precisa de JDK 25 (se a máquina não tiver, o Gradle baixa) e de Docker para os testes de integração.

| Comando | O que faz |
| --- | --- |
| `./gradlew test` | Testes rápidos: sem Docker nem Spring |
| `./gradlew build` | Tudo: testes rápidos, testes de integração com Testcontainers e os jars |
| `docker compose -f infra/compose.yaml up -d` | Sobe a infraestrutura local (Postgres na porta 5433) |
| `./gradlew :services:principal:bootRun` | Sobe o principal (com o Compose no ar); a API fica em `localhost:8080` e a documentação interativa em [`/swagger-ui.html`](http://localhost:8080/swagger-ui.html) |

## Documentação

- [Plano de domínio](docs/domain-design.md): resultado da modelagem DDD (linguagem, contextos, agregados, fluxos e trade-offs).
- [`docs/domain/`](docs/domain/): glossário, mapa de contextos e eventos (em construção).
- [`docs/adr/`](docs/adr/): decisões de arquitetura.
