# Instruções para agentes

Plataforma de venda de ingressos para picos de demanda, em Java 25 e Spring Boot 4.2, com um serviço em Kotlin. O domínio está em [`docs/domain-design.md`](docs/domain-design.md) e em [`docs/domain/`](docs/domain/), que são a fonte da verdade.

## Como rodar

| Comando | O que faz | Precisa de |
| --- | --- | --- |
| `./gradlew test` | Testes rápidos de todos os projetos, sem Spring nem Docker | JDK 25 (o Gradle baixa, se faltar) |
| `./gradlew :services:principal:catalog:test` | Testes rápidos só do catálogo | Idem |
| `./gradlew build` | Tudo: testes rápidos, de integração (Testcontainers), regras de arquitetura e os jars | Docker |

**Pronto quando `./gradlew build` passa.** O build falha com regra de arquitetura quebrada, erro do Error Prone, aviso do compilador do Kotlin ou possível `NullPointerException` (NullAway).

## Onde fica cada coisa

```
services/
  principal/          monolito modular (porta 8080): app, config e os módulos abaixo
    catalog/          eventos, sessões, setores e lotes
    checkout/         pedido e saga do pagamento
    identity/         conta com CPF verificado e login
    payment/          integração com o PSP e o webhook
  inventory/          estoque e reserva de assentos (8081; perfil naive na 8083)
  notification/       e-mails, em Kotlin (8082)
  fake-psp/           meio de pagamento falso (8090)
  queue/              sala de espera (8085)
  demo/               página de demonstração da abertura de venda (8084)
libs/                 architecture (regras), outbox, rate-limit, shared (Money), telemetry (rastros, métricas, registros e clientes HTTP), testing (containers e contratos)
build-logic/          plugins de convenção do Gradle
infra/compose.yaml    Postgres, Redpanda, ElasticMQ, Redis e Grafana (opcional) para rodar na máquina
simulation/           venda simulada com robôs, no k6, e teste do serviço recém-ligado; fora do build e do CI
docs/adr/             decisões de arquitetura
```

## Convenções

- **Pacotes de cada serviço ou módulo:** `domain` (regras, Java puro, sem Spring), `application` (casos de uso e portas), `adapter` (web, banco, mensageria), `config` (montagem com Spring). Um módulo do principal usa outro só pelo pacote `api` dele.
- **Tempo:** sempre de um `Clock` injetado (`Instant.now(clock)`), nunca do relógio do sistema.
- **Nulidade:** tudo é não nulo por padrão; o que pode ser nulo leva `@Nullable` (JSpecify).
- **Idioma:** identificadores em inglês, inclusive nomes de testes; comentários, Javadoc e mensagens em português do Brasil. Nomes do domínio seguem a coluna "nome no código" do [glossário](docs/domain/glossario.md).
- **Testes:** os rápidos ficam em `src/test`, sem Spring nem Docker. Os de integração ficam em `src/integrationTest`, terminam em `IT` e usam os containers de `libs/testing`.
- **Chamadas HTTP:** todo cliente sai do `TracedHttp` (`libs/telemetry`), que separa serviço nosso de empresa de fora.
- **Métricas da venda:** contar com o `CommittedMetrics` (`libs/telemetry`), que espera o banco confirmar, e nunca usar um id como etiqueta. Os painéis ficam em `infra/grafana/dashboards`, e os alertas das metas ([ADR 16](docs/adr/0016-metas-de-servico.md)), em `infra/grafana/alerting`.
- **Registros:** nunca escrever CPF, nome, e-mail, senha ou token; use o id. O filtro da `libs/telemetry` é a segunda proteção, e não pega nomes.
- **Trabalho feito depois** (evento, mensagem na fila): guarda o rastro com o `StoredTrace` e o retoma na hora de fazer.
- **Eventos entre serviços:** o JSON de cada evento tem um exemplo em `libs/testing/src/main/resources/contracts/`, conferido por quem publica e por quem consome.

## Proibido

- Alterar um teste que já existe para fazê-lo passar.
- Acrescentar dependência.
- Criar, ler ou gravar segredos (`.env`, `*.pem`, credenciais).
- Mexer nos caminhos abaixo. Agentes automatizados trabalham só no catálogo (`services/principal/catalog`, e `libs/shared` quando a tarefa pedir); o resto é núcleo, infraestrutura, build ou regra do próprio projeto.

```
.github/**
.claude/**
AGENTS.md
CLAUDE.md
docs/adr/**
gradle/**
gradlew
gradlew.bat
settings.gradle.kts
gradle.properties
**/build.gradle.kts
build-logic/**
buildSrc/**
.gitattributes
libs/architecture/**
libs/testing/**
libs/outbox/**
libs/rate-limit/**
libs/telemetry/**
services/queue/**
services/inventory/**
services/principal/checkout/**
services/principal/identity/**
services/principal/payment/**
services/notification/**
services/fake-psp/**
infra/**
simulation/**
services/principal/src/**
```
