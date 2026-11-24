# Ingressos

Plataforma de venda de ingressos para eventos de alta demanda, construída para concorrência, consistência e sistemas distribuídos em Java.

> **Status:** modelagem do domínio. Ainda não há código.

## O problema

Abre a venda de um show grande e milhares de pessoas entram ao mesmo tempo. O site cai, o mesmo assento aparece para duas pessoas e robôs compram tudo em segundos.

O mesmo padrão aparece em agendas de serviços públicos, em vagas de matrícula e em promoções relâmpago no varejo: um recurso escasso, liberado de uma vez para muita gente, com robôs competindo com pessoas. A venda de ingressos foi escolhida porque junta esse pico com pagamento e reembolso, que é onde a consistência fica mais difícil.

## Documentação

- [Plano de domínio](docs/domain-design.md): resultado da modelagem DDD (linguagem, contextos, agregados, fluxos e trade-offs).
- [`docs/domain/`](docs/domain/): glossário, mapa de contextos e eventos (em construção).
- [`docs/adr/`](docs/adr/): decisões de arquitetura.
