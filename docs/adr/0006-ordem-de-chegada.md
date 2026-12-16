# ADR 6: Ordem de chegada na sala de espera

**Status:** Aceita em 16/12/2026

## Contexto

Numa venda grande, muito mais gente quer comprar do que há ingressos. Quem compra primeiro é a regra mais visível da plataforma, e o público precisa entendê-la e confiar nela.

Características que pesam na escolha:

- **A regra precisa caber numa frase.** "Cheguei antes, compro antes" se explica sozinha. Um sorteio exige confiar em quem sorteia.
- **A corrida muda de lugar, não some.** Com ordem de chegada, ela vai para a abertura da sala de espera, e um robô chega em milissegundos.
- **Entrar na sala inclui uma chamada externa.** A verificação humana ([ADR 7](0007-verificacao-humana-comprada.md)) depende de um fornecedor, e a demora dele varia de uma pessoa para outra.
- **A posição não pode sumir nem mudar** quando a pessoa reconecta, troca de aparelho ou quando o serviço reinicia.

## Decisão

**A sala de espera segue a ordem de chegada, com uma posição por CPF por sessão. Chegada é o instante em que o pedido de entrada é registrado no servidor.**

- **O número é dado na chegada, antes da verificação humana terminar.** Até lá, a posição fica **pendente**: guarda o lugar, mas não pode ser chamada para comprar.
- **Verificação aprovada:** a posição passa a valer, com o mesmo número.
- **Verificação recusada:** a posição é descartada, e o número fica vago. A pessoa pode tentar de novo e recebe um número novo, no fim da fila.
- **Chegou a vez de uma posição ainda pendente:** a fila chama a próxima posição verificada, sem esperar. A pendente mantém o lugar e é chamada assim que for verificada.
- **A posição fica no Postgres da Fila**, com um número crescente dado pelo banco e um índice único por sessão e CPF. Se o teste de carga mostrar que ele não aguenta a abertura da sala, a escolha é revista com esse número na mão.
- **A tela mostra quantas pessoas estão à frente**, sem prometer tempo de espera.

## Alternativas consideradas

**Sorteio na abertura da venda.** Tira a vantagem de quem tem internet mais rápida e alivia o pico na abertura da sala. Mas quem chegou cedo pode ficar no fim, o público precisa confiar no sorteio, e a vantagem do cambista passa a ser ter muitas contas.

**Sorteio para quem chega antes, ordem de chegada para quem chega depois.** É usado por fornecedores de fila virtual. Evita premiar quem chegou horas antes, mas são duas regras para explicar, e uma delas é o sorteio.

**Número só depois da verificação.** Não precisa do estado pendente. Mas a ordem passaria a depender da demora do fornecedor: quem chegou antes poderia ficar atrás de quem teve a resposta mais rápida.

**Posição no Redis desde o começo.** Aguenta mais entradas por segundo. Mas, com a gravação em disco padrão, uma queda pode perder cerca de um segundo de entradas, e o evento de posição atribuída não sairia na mesma transação do outbox.

## Consequências

Positivas:

- A regra é simples de explicar e de conferir.
- Nada externo altera a ordem, nem uma queda do fornecedor da verificação.
- Posição, unicidade por CPF e evento são gravados numa transação só.

Negativas e limites aceitos:

- **A ordem é a de chegada ao servidor, não a do clique.** Quem tem conexão pior continua em desvantagem nos primeiros segundos.
- **O robô rápido chega na frente.** A defesa são as outras regras: verificação humana, conta verificada e uma posição por CPF. O teste com robôs mede se elas compensam; se não compensarem, o sorteio volta à mesa num ADR novo.
- **Sobram números vagos.** O número da posição não é a contagem de pessoas: "pessoas à frente" precisa contar as posições válidas.
- **O Postgres recebe o pico da abertura da sala.** Quanto ele aguenta ainda não foi medido.
