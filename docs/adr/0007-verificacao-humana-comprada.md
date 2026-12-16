# ADR 7: Verificação humana comprada, com posição pendente na falha

**Status:** Aceita em 16/12/2026

## Contexto

Com ordem de chegada ([ADR 6](0006-ordem-de-chegada.md)), um robô consegue os primeiros lugares se nada o impedir. A entrada na sala de espera precisa separar gente de robô.

Características que pesam na escolha:

- **Detectar robô é uma corrida sem fim, e não é o diferencial da plataforma.** O diferencial é o que ela faz com a identidade: uma posição por CPF, limite por comprador e token que não se transfere.
- **Nenhuma verificação é barreira final.** Há serviços que pagam pessoas para resolver desafios.
- **A venda não pode parar porque um terceiro saiu do ar** no minuto da abertura, nem ficar aberta a robôs por isso.
- **Quem clona o repositório roda o projeto sem criar conta.**

## Decisão

**A verificação humana é comprada: Cloudflare Turnstile, atrás de uma porta da Fila, só na entrada da sala de espera.**

- **O servidor valida o token**, com timeout curto e sem segurar a resposta que entrega a posição.
- **Se o Turnstile estiver fora do ar, a pessoa entra com a posição pendente** (ADR 6). Quando ele volta, a página pede um token novo, porque cada um vale 5 minutos. Ninguém perde o lugar, e ninguém compra sem verificação.
- **Cada token serve para uma entrada só, e quem garante isso é a Fila.** Ela guarda o hash do token durante a validade dele, com índice único. O Turnstile também recusa repetição, mas com consistência eventual: nos primeiros segundos, um token repetido pode passar.
- **Nos testes e na máquina local, um adaptador falso** responde no lugar do Turnstile. A chave secreta vem de variável de ambiente, sem valor padrão: fora do perfil local, o serviço não sobe sem ela.
- **CPF nunca vai para o fornecedor.**

## Alternativas consideradas

**Google reCAPTCHA.** Detecção de mercado, mas grátis só até 10 mil avaliações por mês (valor de dezembro de 2026). Uma única abertura grande passaria disso.

**Construir a detecção.** Sem dependência externa no pico, mas começaria fraca e exigiria trabalho permanente num problema que não é do negócio.

**Só limites por CPF e por IP, sem verificação.** Nada externo, mas a corrida da abertura ficaria livre para robôs com contas verificadas.

**Na queda do fornecedor, fechar a entrada.** Seguro contra robôs, mas a venda para por causa de um terceiro, e a ordem de chegada se perde.

**Na queda do fornecedor, deixar entrar sem verificação.** A venda segue, mas derrubar a verificação viraria estratégia de cambista.

**Verificar de novo na hora da compra.** Pegaria quem passou da porta por outro meio, mas poria um desafio na frente da pessoa com o tempo correndo. A confirmação de presença já exige alguém ali.

## Consequências

Positivas:

- O esforço fica nas regras de justiça, não na detecção de robôs.
- Uma queda do fornecedor atrasa a verificação, mas não a fila de quem já foi verificado.
- Trocar de fornecedor é trocar um adaptador.

Negativas e limites aceitos:

- **Se a queda durar até a vez da pessoa, ela espera a volta do fornecedor para comprar.** O lugar continua guardado, mas outras pessoas compram antes.
- **O robô que passa pela porta não é detectado depois.** Ele ainda esbarra nas regras por CPF. O teste com robôs considera que uma parte deles passa.
- **Preço e regras do fornecedor podem mudar.**
- **Quem bloqueia scripts pode não conseguir entrar.** Por enquanto, não há caminho alternativo.
