# Robôs contra pessoas

Uma venda inteira, nos serviços de verdade, com robôs de cambista e pessoas disputando os mesmos ingressos. A pergunta: **que parte do estoque os robôs levam, com e sem as defesas?**

## Resultado

500 ingressos e 1.000 pessoas. Três rodadas de cada situação, todas em [`results.csv`](results.csv).

| Defesas | Contas de robô | Passam pela verificação humana | Ingressos dos robôs, por rodada | Parte do estoque |
| --- | --- | --- | --- | --- |
| Nenhuma | 50 | 50 | 500, 500, 500 | 100% |
| Só a fila | 50 | 5 (10%) | 474, 492, 500 | 95% a 100% |
| Só a fila | 50 | 15 (30%) | 500, 500, 500 | 100% |
| Só a fila | 50 | 50 (100%) | 500, 500, 500 | 100% |
| **Fila e limite por conta** | 50 | 5 (10%) | 30, 30, 30 | **6%** |
| **Fila e limite por conta** | 50 | 15 (30%) | 90, 90, 90 | **18%** |
| **Fila e limite por conta** | 50 | 50 (100%) | 296, 296, 300 | **59% a 60%** |
| **Fila e limite por conta** | **200** | 60 (30%) | 356, 356, 356 | **71%** |

- **A fila sozinha não segura robôs.** Eles chegam primeiro, são chamados primeiro, e cada conta reserva quantas vezes quiser. Cinco contas bastaram para levar quase tudo.
- **O que segura é o limite de 6 ingressos por conta.** O robô deixa de valer pela velocidade e passa a valer pelo número de CPFs que tem.
- **Quem consegue muitos CPFs ainda ganha.** O máximo que os robôs levam é uma conta simples: contas que passam × 6. A verificação humana e o CPF verificado no cadastro são o que mantém esse número baixo.
- Nas 24 vendas, nenhum assento foi vendido duas vezes.

"Só a fila" inclui a ordem de chegada, a verificação humana, o token assinado e os limites de pedidos por minuto.

## Quem é quem

Os comportamentos são suposições, iguais em todas as situações:

| | Robô | Pessoa |
| --- | --- | --- |
| Entra na sala | No instante em que ela abre | Nos primeiros 10 segundos |
| Pergunta a posição | A cada 1,2 segundo | Quando a página manda (5 a 15 segundos) |
| Confirma presença | Na hora | Em 2 a 10 segundos |
| Escolhe os assentos | Na hora | Em 5 a 20 segundos; em 2 a 6, se perdeu a primeira escolha |
| Quer | Tudo: 20 pedidos de 6 assentos de uma vez, até ninguém mais deixar | 2 assentos juntos |

A sala abre 15 segundos antes da venda. Cada conta é criada pela API, com um CPF próprio.

## O que o teste não diz

- **Quantos robôs a Cloudflare pega.** A verificação humana é a falsa, e a parte que passa (10%, 30% e 100%) é um parâmetro. Uma conta recusada não tenta de novo.
  Contra um cambista profissional, o caso a esperar é o de 100%: ele paga um serviço que resolve a verificação e entrega o código pronto. Num [estudo da Universidade Internacional da Flórida](https://arxiv.org/abs/2607.18659), seis dos sete serviços pagos aceitavam o Turnstile, a verificação usada pelo sistema, e esses seis passaram em 100% das tentativas. A verificação barra o robô simples e encarece o resto; quem segura o profissional é o limite por conta.
- **Quantos CPFs um cambista tem.** 50 e 200 são exemplos.
- **Quantos ingressos seriam pagos.** Conta o que foi reservado; a venda termina quando os 500 assentos têm dono.
- **A capacidade em produção.** O k6 e os serviços dividem a mesma máquina (WSL, 14 processadores lógicos, 10 GB de memória).

## Serviço recém-ligado

Outra pergunta, em outro teste: **um serviço que acabou de ligar aguenta a primeira leva de pedidos?** É o caso de um servidor criado no meio da abertura de vendas. O teste liga o principal do zero e manda 40 cadastros no mesmo instante. Em cada jeito de ligar, foram duas baterias de 8 vezes:

| Como o principal é ligado | Travou | Tempo da primeira leva |
| --- | --- | --- |
| Do jar único do Spring Boot | **8 de 16** | 0,9 a 1,7 s, quando não travou |
| Desempacotado | **0 de 16** | 0,9 a 1,5 s |
| Desempacotado e aquecido | 0 de 8 | **0,4 a 0,9 s** |

- **Por que trava:** o Java carrega cada classe no primeiro uso, e quem lê as bibliotecas de dentro do jar único é um leitor com uma trava. Uma virtual thread que espera uma classe carregar não cede a thread do sistema. Se todas ficam assim, quem recebeu a trava não tem onde rodar, e o serviço para de vez.
- **O que mudou:** os serviços rodam desempacotados (`./gradlew unpack`), sem esse leitor. O principal também se aquece: ao ligar, manda três cadastros inválidos a si mesmo, que são recusados sem chegar ao banco.
- **O que não prova:** zero em 16 é um bom sinal, não uma garantia. O aquecimento só carrega o que esses pedidos usam. Os testes rodaram na mesma máquina, com os três jeitos ligando ao mesmo tempo.

```bash
./gradlew unpack
./simulation/fresh-start.sh 8    # 8 vezes de cada jeito: levou 2 minutos e meio; só no Linux
```

## Como rodar

Precisa de JDK 25 e de Docker. O k6 roda numa imagem, sem instalar nada. Pare antes o que estiver usando as portas de desenvolvimento: a simulação sobe uma infraestrutura própria nelas e a apaga no fim.

```bash
./gradlew unpack
./simulation/run.sh            # 3 rodadas de cada situação: levou cerca de 40 minutos
./simulation/run.sh 1 limit    # 1 rodada, só com todas as defesas (none, queue ou limit)
```

O resultado sai em `simulation/build/results.csv`. `SEATS`, `PEOPLE` e `ROBOTS` mudam o tamanho da venda.

As defesas são ligadas e desligadas só por configuração: o código é o mesmo em todas as situações. O limite de cadastros por rede fica desligado em todas, porque mais de mil contas saem do mesmo endereço.
