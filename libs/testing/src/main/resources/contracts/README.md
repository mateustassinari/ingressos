# Contratos dos eventos

Um exemplo de cada evento publicado entre serviços, no formato exato do JSON da mensagem.

- O teste de **quem publica** confere que produz exatamente este JSON a partir do mesmo dado.
- O teste de **quem consome** confere que lê este JSON e entende cada campo.

Se um lado mudar o formato sem o outro, um dos dois testes quebra. Mudança incompatível vira uma
versão nova do evento (`event-version` no cabeçalho) e um arquivo novo, como `event-day-published.v2.json`.
