# ADR 14: Token da fila assinado com par de chaves

**Status:** Aceita em 21/12/2026

## Contexto

Quem é chamado pela fila reserva direto no Inventário, sem passar pelo principal ([ADR 3](0003-saga-orquestrada-pelo-checkout.md)). O Inventário precisa saber que a pessoa foi mesmo chamada, e para qual sessão. Hoje, o "token" é o id do comprador sem assinatura: basta inventar um para furar a fila.

Características que pesam na escolha:

- **O Inventário não consulta a Fila no caminho da reserva.** O pico não pode depender de dois serviços no ar ao mesmo tempo.
- **Só a Fila pode decidir quem entra.** Outro serviço invadido não deve conseguir criar tokens.
- **O token passa pelo navegador da pessoa,** que pode ler, copiar e tentar alterar.
- **Quem clona o repositório roda o projeto sem gerar chaves,** e nenhuma chave vai para o Git.

## Decisão

**A Fila entrega um JWT assinado com ES256. A chave que assina fica só nela; o Inventário confere com a chave pública.**

O que o token leva:

| Campo | Para quê |
| --- | --- |
| Id da conta | De quem é a vez ([ADR 8](0008-identidade-cpf-verificado.md)) |
| Id da sessão do evento | Vale só para aquela venda |
| Quem emitiu e para quem | Um token de login não serve como token da fila, nem o contrário |
| Validade | Curta e configurável |
| Id do token | Rastrear nos logs sem gravar o token inteiro |

Como o Inventário confere:

- **Assinatura, emissor, destino, validade e sessão,** com o algoritmo fixo em ES256. O algoritmo escrito no token não é levado em conta.
- **Token vencido ou de outra sessão é recusado,** antes de tocar no estoque.
- **O mesmo token serve para mais de uma tentativa até vencer.** Na reserva parcial, a pessoa pode desistir e escolher outros assentos ([ADR 2](0002-reserva-por-assento.md)).

Chaves:

- **Quem assina publica a chave pública num endereço HTTP (JWKS).** Quem confere guarda uma cópia em memória e a renova em segundo plano, fora do caminho da reserva. Se a Fila cair, a cópia continua valendo.
- **Cada chave tem um identificador, e duas podem valer ao mesmo tempo.** Assim, a troca de chave não derruba os tokens já entregues.
- **A chave privada vem de variável de ambiente, sem valor padrão.** No perfil local, o serviço cria um par ao subir e o guarda só em memória.

A geração e a conferência usam o Spring Security, com a biblioteca Nimbus que ele já traz.

## Alternativas consideradas

**Uma chave só, compartilhada (HMAC).** Mais simples e mais rápida. Mas quem confere também consegue assinar: o Inventário invadido criaria tokens à vontade.

**Token aleatório, consultado na Fila a cada reserva.** Dá para cancelar na hora, mas põe uma chamada entre serviços no pico, e a reserva para se a Fila cair.

**Token aleatório num Redis compartilhado.** Evita chamar a Fila, mas os dois serviços passam a dividir um armazenamento, que vira ponto único de falha da reserva.

**RSA no lugar de ES256.** Confere mais rápido, mas a assinatura é bem maior, e o token vai em cada pedido. A conferência será medida no teste de carga.

**Chave pública em arquivo de configuração.** Dispensa o endereço HTTP, mas cada troca de chave exigiria atualizar todos os serviços que conferem, e o projeto não rodaria localmente sem gerar chaves.

**Token de uso único.** Impediria a repetição, mas quem recebesse uma reserva parcial perderia a vez ao tentar outros assentos.

## Consequências

Positivas:

- Ninguém fura a fila inventando um token, e o Inventário invadido não cria nenhum.
- A reserva continua funcionando com a Fila fora do ar, para quem já foi chamado.

Negativas e limites aceitos:

- **Um token entregue não pode ser cancelado.** A validade curta limita o problema.
- **Quem copia o token de outra pessoa consegue reservar com ele.** A reserva sai em nome da conta do token, e só ela consegue pagar. O dono pode ficar com assentos presos até a reserva vencer.
- **Até o token vencer, a pessoa pode reservar várias vezes.** O limite de ingressos por conta é outra regra, do Inventário, e ainda não existe.
- **O Inventário só começa a aceitar reservas depois de buscar a chave pública uma vez.** Se ele subir com a Fila fora do ar, as reservas são recusadas até ela voltar.
- **No perfil local, reiniciar a Fila invalida os tokens já entregues,** porque o par de chaves é novo.
- **Relógios desalinhados entre servidores podem recusar um token válido.** A conferência aceita uma tolerância pequena.
