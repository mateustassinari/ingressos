# ADR 8: Conta com CPF verificado, e só o id da conta circula

**Status:** Aceita em 21/12/2026

## Contexto

As regras contra cambista falam em CPF: um lugar na fila por CPF ([ADR 6](0006-ordem-de-chegada.md)) e um limite de ingressos por CPF ([ADR 2](0002-reserva-por-assento.md)). Para valerem, alguém precisa garantir que o CPF é real e que cada pessoa tem uma conta só. Hoje isso não existe: o comprador chega ao Checkout num cabeçalho que qualquer um preenche.

Características que pesam na escolha:

- **A verificação do CPF depende de um fornecedor externo** e não pode acontecer no pico da venda.
- **CPF é dado pessoal,** e uma base com milhões deles é um alvo. Cada serviço que o guarda aumenta o estrago de um vazamento.
- **A Fila e o Inventário precisam saber se é a mesma pessoa,** não quem ela é.
- **A Fila não chama outros serviços durante a venda.**

## Decisão

**A Identidade verifica o CPF no cadastro e aceita uma conta por CPF. Os outros contextos conhecem só o id da conta.**

Cadastro e login:

- **A Identidade é um módulo do principal,** com schema próprio.
- **A conta tem nome, e-mail, senha e CPF.** O CPF é conferido no cadastro, atrás de uma porta. O fornecedor é falso neste projeto: aceita ou recusa conforme o número e pode ser posto fora do ar.
- **Sem verificação, sem conta.** Com o fornecedor fora do ar, o cadastro pede para tentar mais tarde. Quem já tem conta não é afetado.
- **A senha é guardada com bcrypt,** pelo Spring Security.

CPF:

- **O CPF é guardado cifrado** (AES-256-GCM) e pode ser lido de volta, mas só dentro da Identidade. A mesma pessoa cifrada duas vezes gera textos diferentes, então o texto cifrado não serve para comparar.
- **Para comparar, há um código calculado do CPF** com outra chave secreta (HMAC-SHA-256). Um índice único nesse código garante uma conta por CPF, mesmo com dois cadastros simultâneos.
- **As duas chaves vêm de variáveis de ambiente, sem valor padrão,** e nunca ficam no banco. Cada CPF cifrado guarda o identificador da chave usada, para que a troca de chave possa ser feita aos poucos.
- **O CPF não sai da Identidade:** não vai em token, evento nem log. A API mostra ao dono da conta só o CPF mascarado (`***.456.789-**`).
- **"Por CPF" nas regras dos outros contextos passa a ser "por conta".** Como há uma conta por CPF, a regra é a mesma. Isso vale para o índice único da Fila descrito no ADR 6.

Quem está logado:

- **O login devolve um token assinado e de curta duração,** com o id da conta. O principal e a Fila conferem a assinatura sozinhos, sem consultar a Identidade.
- **Assinatura com par de chaves:** só a Identidade tem a chave que assina. Formato e troca de chaves seguem o [ADR 14](0014-token-da-fila-assinado.md).

## Alternativas consideradas

**Levar o CPF nos tokens e em cada serviço.** Era o desenho inicial. Dispensa confiar na Identidade para a unicidade, mas um token assinado pode ser lido por qualquer um que o tenha: o CPF apareceria no navegador, em logs e em ferramentas de monitoramento.

**Guardar só o código, sem o CPF cifrado.** É o mais seguro: nem com as chaves dá para ler o número diretamente do banco. Mas o CPF será necessário para emitir nota e para o ingresso nominal, e a pessoa teria de informá-lo de novo. Também não daria para trocar a chave do código, porque ele não poderia ser recalculado.

**Chave num cofre da nuvem, como o AWS KMS.** A chave nunca sai do cofre: o programa pede para ele decifrar, cada leitura fica registrada, e o acesso pode ser cortado na hora. É a evolução prevista para quando o projeto rodar na nuvem. Por enquanto, exigiria uma conta na AWS para rodar na máquina.

**Uma chave só para cifrar e para o código.** Uma chave a menos para guardar, mas perder uma proteção derrubaria a outra.

**Guardar o hash simples do CPF, sem chave.** Não protege: há poucos CPFs possíveis, e dá para calcular o hash de todos e comparar.

**Só conferir o dígito verificador.** Sem fornecedor, mas qualquer gerador de CPF passaria, e o limite por pessoa não significaria nada.

**Verificar o CPF na entrada da fila.** Traria uma chamada externa para o minuto de maior pico.

**Provedor de identidade pronto, como o Keycloak.** Traz login, sessões e recuperação de senha prontos. É mais um serviço pesado para rodar na máquina, e a regra que interessa, uma conta por CPF verificado, continuaria sendo escrita aqui.

**Sessão em cookie, como em um site comum.** Mais fácil de encerrar, mas a Fila teria de consultar a Identidade ou dividir com ela o armazenamento das sessões.

## Consequências

Positivas:

- Um vazamento da Fila, do Inventário, de um token ou só do banco da Identidade não expõe CPF.
- A fila anda mesmo com a Identidade fora do ar, para quem já está logado e enquanto o token valer.
- As regras por pessoa não dependem de chamada externa no pico.

Negativas e limites aceitos:

- **A unicidade depende só da Identidade.** Se ela errar, os outros contextos não percebem. Por isso a garantia fica no índice do banco, com teste de cadastros simultâneos.
- **O token de login não pode ser cancelado antes de vencer.** A validade curta limita o problema.
- **Quem conseguir o banco e as chaves lê todos os CPFs.** Um sistema que consegue ler o CPF de volta não tem como evitar isso, só dificultar: as chaves ficam fora do banco, e o cofre é o próximo passo.
- **Perder a chave que cifra perde os CPFs guardados.** As contas continuam funcionando, mas o número precisaria ser pedido de novo.
- **Trocar a chave do código exige recalcular o de todas as contas,** lendo cada CPF cifrado.
- **Verificar o CPF não prova que ele é de quem digitou.** Quem souber os dados de outra pessoa pode criar a conta antes dela.
- **Recusar um CPF repetido revela que ele já tem conta.** A resposta do cadastro diz isso sem mostrar qual é a conta.
- **Não há como apagar a conta por enquanto.** Quando houver, o mesmo CPF precisa voltar com o mesmo id: com um id novo, o limite de compra recomeçaria do zero.
- **Recuperação de senha e confirmação de e-mail ficam de fora.**
