# Ingressos

[![CI](https://github.com/mateustassinari/ingressos/actions/workflows/ci.yml/badge.svg)](https://github.com/mateustassinari/ingressos/actions/workflows/ci.yml)

Plataforma de venda de ingressos para eventos de alta demanda, construída para concorrência, consistência e sistemas distribuídos em Java.

> **Status:** fundação pronta. Uma compra atravessa o sistema inteiro: o catálogo publica a sessão, o Inventário monta o estoque e reserva os assentos, o Checkout cobra no PSP, o webhook confirma, os assentos são vendidos e a Notificação envia o e-mail. A sala de espera (`queue`) guarda os lugares e chama as pessoas, e só reserva quem foi chamado.

## O problema

Abre a venda de um show grande e milhares de pessoas entram ao mesmo tempo. O site cai, o mesmo assento aparece para duas pessoas e robôs compram tudo em segundos.

O mesmo padrão aparece em agendas de serviços públicos, em vagas de matrícula e em promoções relâmpago no varejo: um recurso escasso, liberado de uma vez para muita gente, com robôs competindo com pessoas. A venda de ingressos foi escolhida porque junta esse pico com pagamento e reembolso, que é onde a consistência fica mais difícil.

## Robôs contra pessoas

Numa venda simulada de 500 ingressos, com 1.000 pessoas e 50 contas de robô, a parte do estoque que os robôs levaram:

| Defesas | 10% dos robôs passam pela verificação humana | 30% passam | Todos passam |
| --- | --- | --- | --- |
| Nenhuma | — | — | 100% |
| Só a fila | 95% a 100% | 100% | 100% |
| Fila e limite de 6 por conta | **6%** | **18%** | **59% a 60%** |

O limite troca a corrida de velocidade por uma de CPFs: com 200 contas em vez de 50, e 30% passando, os robôs levaram 71%. O método, as suposições e como repetir estão em [`simulation/`](simulation/README.md).

## Serviços

| Serviço | Porta | O que faz |
| --- | --- | --- |
| `principal` | 8080 | Monolito modular: identidade (conta e login), catálogo, checkout (pedido e saga) e pagamento (PSP e webhook) |
| `inventory` | 8081 | Estoque e reserva de assentos e de pista, sem assento duplicado nem venda acima da capacidade |
| `notification` | 8082 | Lê os eventos e envia os e-mails por uma fila de trabalho (em Kotlin) |
| `fake-psp` | 8090 | Meio de pagamento falso: aprova, recusa, demora, perde o webhook ou sai do ar |
| `queue` | 8085 | Sala de espera: um lugar por conta, por ordem de chegada, e a chamada para comprar |
| `demo` | 8084 | Página que abre uma venda e mostra o assento duplicado e o lote que não volta |

Os serviços trocam eventos pelo Redpanda, com outbox ([ADR 12](docs/adr/0012-redpanda-eventos-sqs-tarefas.md)), e a Notificação usa o SQS como fila, emulado localmente pelo ElasticMQ ([ADR 13](docs/adr/0013-elasticmq-sqs-local.md)).

## Como rodar

Precisa de JDK 25 (se a máquina não tiver, o Gradle baixa) e de Docker para os testes de integração.

| Comando | O que faz |
| --- | --- |
| `./gradlew test` | Testes rápidos: sem Docker nem Spring. Recompilando tudo, levou 47 s na máquina de desenvolvimento (WSL, 2 workers do Gradle) |
| `./gradlew build` | Tudo: testes rápidos, testes de integração com Testcontainers, regras de arquitetura e os jars |

Para subir o sistema inteiro na máquina:

```bash
docker compose -f infra/compose.yaml up -d   # Postgres (5433), Redpanda (19092), ElasticMQ (9324) e Redis (6379)
./gradlew unpack                             # deixa cada serviço pronto em build/app
java -jar services/principal/build/app/principal.jar --spring.profiles.active=dev   # um terminal por serviço, com o JDK 25
java -jar services/inventory/build/app/inventory.jar
java -jar services/fake-psp/build/app/fake-psp.jar --spring.profiles.active=dev
java -jar services/notification/build/app/notification.jar
java -jar services/queue/build/app/queue.jar --spring.profiles.active=dev
```

Os serviços rodam desempacotados, com as bibliotecas em `lib/`, e não do jar único do Spring Boot: dele, a primeira leva de pedidos chegou a [travar o principal](simulation/README.md#serviço-recém-ligado).

O perfil `dev` traz os segredos da máquina local: o do webhook, igual no principal e no PSP falso, e as chaves que protegem o CPF. As que assinam os tokens de login e da fila são criadas a cada subida. Fora dela, cada um vem de uma variável de ambiente (`PSP_WEBHOOK_SECRET`, `IDENTITY_CPF_KEY`, `IDENTITY_CPF_LOOKUP_KEY`, `IDENTITY_SIGNING_KEY` e `QUEUE_SIGNING_KEY`), e sem elas o serviço não sobe.

A API do principal fica em `localhost:8080`, com a documentação interativa em [`/swagger-ui.html`](http://localhost:8080/swagger-ui.html).

### Conta e login

Fazer e consultar pedidos exige login ([ADR 8](docs/adr/0008-identidade-cpf-verificado.md)). A verificação do CPF é falsa: aprova qualquer número com os dígitos certos, menos os que começam com `999`.

```bash
curl -X POST localhost:8080/accounts -H 'Content-Type: application/json' \
  -d '{"name": "Ana Exemplo", "email": "ana@exemplo.com", "password": "Ingressos!2027", "cpf": "529.982.247-25"}'
curl -X POST localhost:8080/accounts/login -H 'Content-Type: application/json' \
  -d '{"email": "ana@exemplo.com", "password": "Ingressos!2027"}'
```

O `accessToken` da resposta vale 1 hora e vai no cabeçalho `Authorization: Bearer` dos pedidos. Criar e publicar eventos ainda não exige login.

### Limites de pedidos

Quem insiste demais recebe 429, com o tempo de espera no cabeçalho `Retry-After`:

| Ação | Conta por | Limite |
| --- | --- | --- |
| Errar a senha | E-mail e rede | 5 em 15 minutos |
| Errar a senha, em qualquer conta | Rede | 100 em 15 minutos |
| Criar conta | Rede | 20 em 10 minutos |
| Entrar na fila, consultar e confirmar | Conta | 60 por minuto |
| Reservar e desistir | Conta | 20 por minuto |

Uma rede é um endereço IPv4 ou uma faixa /64 de IPv6. A contagem fica no Redis e vale para todas as instâncias. Sem o Redis, tudo funciona, mas sem limite. Os números ficam em `limits`, no `application.yml` de cada serviço.

### Sala de espera

Publicar uma sessão pelo principal cria a sala dela na Fila. `GET localhost:8085/event-days/{id}/waiting-room` diz quando ela abre. Com a sala aberta, a pessoa entra com o token de login:

```bash
curl -X POST localhost:8085/event-days/{id}/queue-position -H 'Authorization: Bearer {accessToken}' \
  -H 'Content-Type: application/json' -d '{"verificationToken": "qualquer-texto"}'
```

A resposta traz quantas pessoas estão à frente e em quantos segundos perguntar de novo, com `GET` no mesmo endereço.

Aberta a venda, a Fila chama 5 pessoas por segundo em cada sala. Quem aparece como `CALLED` tem 2 minutos para confirmar com `POST` em `/event-days/{id}/queue-position/presence`. Quem não confirma volta para trás, cerca de 1.500 pessoas depois, e só tem mais uma chance. Os três valores ficam em `queue.calling`, no `application.yml`.

Se o meio de pagamento cair, a Fila para de chamar em todas as salas ([ADR 10](docs/adr/0010-pausa-da-fila.md)): `paused` vem verdadeiro na posição, ninguém perde o lugar, e quem estava sendo chamado ganha os 2 minutos de novo na volta. O ritmo volta aos poucos, de 1 a 5 pessoas por segundo em 40 segundos. Para ver, derrube o PSP falso e faça pelo menos 5 pagamentos em 10 segundos:

```bash
curl -X POST localhost:8090/admin/outage -H 'Content-Type: application/json' -d '{"down": true}'   # false traz de volta
```

Confirmada a presença, a resposta traz o `admissionToken`, que vale 10 minutos (`queue.admission.validity`) e só para aquela sessão ([ADR 14](docs/adr/0014-token-da-fila-assinado.md)). É com ele, e não com o login, que a pessoa reserva direto no Inventário:

```bash
curl -X POST localhost:8081/event-days/{id}/holds -H 'X-Admission-Token: {admissionToken}' \
  -H "Idempotency-Key: $(uuidgen)" -H 'Content-Type: application/json' -d '{"section": "Plateia", "seats": ["A1", "A2"]}'
```

Na pista não há lugar marcado: o pedido leva a quantidade, `{"section": "Pista", "quantity": 2}`. Nos dois casos a reserva pode sair parcial: quem pede 4 e só encontra 3 recebe `partial` verdadeiro e fica com as 3 ou desiste ([ADR 2](docs/adr/0002-reserva-por-assento.md)).

O preço é o do lote que vale na hora da reserva, e não muda até o pagamento. Um lote acaba quando vende a quantidade dele (`maxQuantity`) ou quando chega a data (`availableUntil`), o que vier primeiro. O que vale agora aparece em `GET /event-days/{id}/seat-map`.

O Inventário confere o token com a chave pública da Fila, que ele guarda em memória. Recarregar a página devolve o token com o mesmo prazo. Quem deixa o prazo passar pode entrar de novo, no fim da fila.

O Inventário avisa a Fila, pelo Redpanda, quando o número de vagas muda. Sem nenhuma livre, ninguém é chamado, e `noTicketsNow` vem verdadeiro na posição. Enquanto houver reserva sem pagar, os primeiros da fila continuam esperando, 3 pessoas para cada vaga que pode voltar (`queue.calling.people-per-ticket`). Os outros perdem o lugar com `dropReason` igual a `SOLD_OUT`, e quem chega sem chance recebe 409. Se uma vaga volta, a chamada recomeça sozinha.

Cada conta tem no máximo 6 ingressos por sessão, somando os reservados e os comprados, na pista e nas cadeiras (`inventory.purchase-limit`). O pedido que passa do limite é recusado inteiro, com 422, e `remaining` diz quantos ainda cabem. Uma reserva que vence ou é liberada deixa de contar.

No perfil `dev`, a verificação humana é falsa: recusa os tokens que começam com `robot` e aprova os outros. Fora dele, quem confere é o Cloudflare Turnstile ([ADR 7](docs/adr/0007-verificacao-humana-comprada.md)), e a Fila não sobe sem estas variáveis:

| Variável | Valor |
| --- | --- |
| `HUMAN_VERIFICATION_PROVIDER` | `turnstile` |
| `TURNSTILE_SECRET_KEY` | A chave secreta do widget |
| `TURNSTILE_HOSTNAMES` | Os endereços do site, separados por vírgula |

Só um token recusado faz a pessoa perder o lugar. Se ele venceu, se a Cloudflare caiu ou se a chave está errada, a posição fica pendente, e `needsVerification` pede outro token.

Para testar com a Cloudflare sem criar conta, use as [chaves públicas de teste](https://developers.cloudflare.com/turnstile/troubleshooting/testing/), que só valem no perfil `dev`. Esta aprova qualquer token:

```bash
HUMAN_VERIFICATION_PROVIDER=turnstile TURNSTILE_HOSTNAMES=example.com TURNSTILE_SECRET_KEY=1x0000000000000000000000000000000AA \
  java -jar services/queue/build/app/queue.jar --spring.profiles.active=dev
```

### Rastros, métricas e registros

Para ver no Grafana por onde cada pedido passou ([ADR 15](docs/adr/0015-observabilidade-opentelemetry.md)), suba a infraestrutura com o perfil `observability` e ligue o envio nos serviços:

```bash
docker compose -f infra/compose.yaml --profile observability up -d   # 3,8 GB em disco; de 0,5 a 1 GB de memória
export TELEMETRY_ENABLED=true                                        # em cada terminal, antes do java -jar
```

A tela fica em `localhost:3000`, sem senha, e abre na **Venda ao vivo**: a fila, os assentos, as reservas, os pagamentos e os e-mails de todas as vendas abertas, a cada 10 segundos. Em **Explore**, escolha **Tempo** para os rastros, **Prometheus** para as métricas e **Loki** para os registros. Um `POST /orders`, por exemplo, mostra o principal, o Inventário e a chamada ao PSP numa linha do tempo só. O aviso de pagamento aprovado mostra o resto, até o e-mail, com um link para o pedido.

Para achar tudo de um pedido ou de uma reserva, busque pelo id:

```
{ span.ingressos.order.id = "1bc985ca-f05d-4902-b0ad-cb951d2db50d" }
{ span.ingressos.hold.id = "6115bf2c-4476-42a3-a70d-8c6f231fba3a" }
```

Num rastro, **Related logs** mostra o que os serviços escreveram naquela compra. De um erro, saem o tipo e o lugar no código, sem a mensagem, que pode citar um dado da pessoa; a mensagem completa fica no registro local. E-mail, CPF e token saem como `***`.

Enviam dados o principal, a Fila, o Inventário e a Notificação. O PSP falso e a página de demonstração, não: fazem o papel de quem está de fora, e o número do rastro nunca é enviado a uma empresa de fora.

#### Metas e alertas

O painel **Metas da venda** mostra o que é prometido ao comprador e quanto da margem de erro ainda resta ([ADR 16](docs/adr/0016-metas-de-servico.md)):

| Parte | Meta |
| --- | --- |
| Fila | 99,9% das entradas sem erro nosso |
| Reserva | 99% respondidas em até 500 ms |
| Compra | 99,5% dos pedidos com resultado em até 1 minuto |

O alerta olha a velocidade em que a margem é gasta: um erro isolado não avisa ninguém, e uma queda avisa em minutos. O PSP fora do ar tem um alerta próprio, porque para a venda inteira. Para vê-lo, derrube o PSP falso durante uma venda, como em [Sala de espera](#sala-de-espera). Os alertas aparecem no próprio painel.

O principal, a Fila e o Inventário dizem se estão prontos para receber gente em `/actuator/health/readiness`: 503 enquanto ligam, 200 depois. O principal só fica pronto depois de se aquecer.

### Página de demonstração

A página abre uma venda de verdade: publica uma sessão pelo principal e põe 300 compradores para reservar ao mesmo tempo em duas instalações do Inventário, a correta e uma com a reserva ingênua, que duplica assentos. Uma segunda cena esgota o Lote 1, deixa vencer a reserva de um comprador que não paga e mostra que os assentos voltam, mas o lote, não.

Com o Postgres, o Redpanda e o principal rodando como acima, suba as duas instalações do Inventário com o perfil `demo` (a reserva vence em 8 s) e a página:

```bash
java -jar services/inventory/build/app/inventory.jar --spring.profiles.active=demo
java -jar services/inventory/build/app/inventory.jar --spring.profiles.active=naive,demo   # a ingênua, na 8083
java -jar services/demo/build/app/demo.jar
```

Os compradores são simulados e não passam pela Fila: a própria página assina os tokens deles, e o Inventário no perfil `demo` confia só nela.

Abra [`localhost:8084`](http://localhost:8084). No WSL, o navegador do Windows só alcança a página se ela escutar em todas as interfaces: suba o `demo` com `SERVER_ADDRESS=0.0.0.0` na frente do comando. A instalação ingênua guarda o estoque no schema `naive` e não publica eventos. O mapa de assentos de cada uma fica em `GET /event-days/{id}/seat-map`.

## Documentação

- [Plano de domínio](docs/domain-design.md): resultado da modelagem DDD (linguagem, contextos, agregados, fluxos e trade-offs).
- [`docs/domain/`](docs/domain/): glossário, mapa de contextos e eventos (em construção).
- [`docs/adr/`](docs/adr/): decisões de arquitetura.
- [`simulation/`](simulation/README.md): a venda simulada com robôs.
- [`AGENTS.md`](AGENTS.md): instruções para agentes de código (como rodar, onde fica cada coisa, o que é proibido).
