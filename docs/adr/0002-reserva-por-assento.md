# ADR 2: Reserva por assento, com resultado parcial

**Status:** Aceita em 24/11/2026

## Contexto

No setor numerado, cada assento só pode ser vendido uma vez. A questão é qual unidade o sistema trata como indivisível na hora de reservar: isso define o que é disputado entre compradores e, portanto, o que precisa de lock.

Características que pesam na escolha:

- **Pico de disputa.** Na abertura de uma venda grande, milhares de compradores liberados pela fila reservam ao mesmo tempo no mesmo setor.
- **Compras em grupo.** A maioria das reservas pede de 2 a 6 assentos vizinhos, e os grupos de compradores diferentes se sobrepõem (dois grupos querendo F11 e F12 no mesmo segundo).
- **O mapa muda enquanto a pessoa olha.** No pico, um conjunto que aparecia livre na tela pode já ter sido reservado quando o pedido chega.
- **Quem compra quer escolher.** Para quem vai com amigos, ficar junto importa mais do que o lugar exato. Se o conjunto escolhido não está mais inteiro, o comprador prefere decidir: tentar outro conjunto, aceitar os lugares que conseguiu ou desistir.
- **Outras regras atravessam o assento.** O limite de ingressos por CPF e o preço do lote vigente valem para a reserva inteira, não para um assento.

O setor por capacidade (pista) não entra aqui: lá não há assento, só um contador por setor, e a forma de aguentar esse ponto de disputa é o ADR 4.

## Decisão

**O agregado é o assento (`Seat`), e a reserva de um grupo pode sair parcial.**

- Um pedido de vários assentos tenta reservar cada um. Os que estiverem livres ficam reservados para o comprador, com o preço travado; os que já tinham sido pegos ficam de fora.
- A tela mostra o resultado (por exemplo, 3 de 4). O comprador escolhe entre:
  - seguir para o pagamento com os assentos obtidos;
  - liberar e tentar outro conjunto disponível;
  - desistir.
- **Liberar é imediato e sem custo:** os assentos voltam ao estoque na hora e não contam no limite de ingressos por CPF.
- O evento `HoldCreated` registra os assentos pedidos e os obtidos; quando diferem, a reserva foi parcial.
- Como garantir que o assento não é reservado duas vezes, e como manter o limite por CPF e o lote corretos na mesma operação, fica para o ADR 4, decidido com testes de carga.

A escolha segue a lógica do negócio: o sistema não decide pelo comprador o que fazer quando o conjunto não está mais inteiro, e não segura o setor inteiro para atender um grupo.

## Alternativas consideradas

**Setor como agregado, com reserva tudo ou nada.** O grupo fica atômico de forma natural, e capacidade e lote moram no mesmo lugar. Mas todo o setor vira um único ponto de disputa: no pico, as reservas do setor inteiro passam a ser atendidas uma de cada vez, e com lock otimista a maioria das tentativas falharia e voltaria para nova tentativa. É o gargalo que a fila virtual existe para evitar.

**Assento como agregado, com o grupo tudo ou nada (lock em ordem fixa).** Os assentos do grupo são travados numa transação só, sempre na mesma ordem, o que evita deadlock entre grupos sobrepostos. Resolve a atomicidade sem o gargalo do setor, mas o sistema decide pelo comprador: se um assento falhou, ele perde também os que estavam livres, sem chance de aceitá-los. Também alonga a transação e aumenta os rollbacks sob disputa. Como usa o mesmo agregado, pode virar uma opção no futuro sem mudar este modelo.

**Fileira ou bloco como agregado.** Meio-termo entre assento e setor, mas a fronteira é arbitrária: grupos que atravessam fileiras voltam ao problema, e a disputa por fileira continua alta nas áreas mais procuradas.

**O comprador escolhe antes: "aceito parcial" ou "tudo ou nada".** Atende os dois desejos, mas cria um segundo caminho de reserva para manter e testar. O mesmo efeito é obtido com o resultado parcial e a liberação sem custo.

## Consequências

Positivas:

- Compradores só disputam quando querem o mesmo assento; grupos que não se sobrepõem não se bloqueiam, e não há deadlock entre grupos.
- O comprador mantém o controle sobre o que fazer quando o conjunto não está mais inteiro.
- O teste de carga mede a disputa por assento, que é a unidade real do problema.

Negativas e limites aceitos:

- **O grupo pode ficar separado.** A interface precisa deixar claro quais assentos foram obtidos antes de o comprador seguir para o pagamento.
- **Assentos presos por instantes.** Entre a reserva parcial e a liberação, os assentos obtidos aparecem como ocupados para os outros compradores.
- **Liberar sem custo permite tentativas repetidas.** Um robô poderia reservar e liberar em sequência para sondar o mapa. A validade do token da fila e os limites de tentativa precisam tratar isso no desenho do anti-bot.
- **A reserva ainda toca mais de um agregado.** O limite por CPF e o lote vigente cruzam vários assentos; a operação de reserva quebra de propósito a regra de "um agregado por transação", e o mecanismo é decidido no ADR 4.
