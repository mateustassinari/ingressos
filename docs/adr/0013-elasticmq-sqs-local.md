# ADR 13: ElasticMQ como SQS local

**Status:** Aceita em 14/12/2026. Substitui o trecho do [ADR 12](0012-redpanda-eventos-sqs-tarefas.md) que diz que o SQS roda localmente no LocalStack; o resto do ADR 12 continua valendo.

## Contexto

O ADR 12 escolheu o SQS para as tarefas de trabalho e o LocalStack para emulá-lo na máquina e nos testes. Desde a versão 2026.03.0 (23/03/2026), a imagem do LocalStack juntou as edições Community e Pro e só sobe com um token de conta. Há plano grátis, mas com cadastro, só para uso não comercial, e o token vira um segredo na máquina e na CI. As imagens antigas, que sobem sem token, não recebem mais correções.

Características que pesam na escolha:

- **Quem clona o repositório roda os testes sem criar conta**, e a CI não guarda segredo só para subir um emulador.
- **A máquina de desenvolvimento tem pouca memória.**
- **Na AWS, a fila é o SQS de verdade.** O emulador só precisa da API do SQS: hoje nenhum outro serviço da AWS roda localmente.

## Decisão

**O SQS roda localmente no ElasticMQ** (`softwaremill/elasticmq-native`, versão fixada).

- O código usa o AWS SDK v2. O mesmo cliente fala com o ElasticMQ e com o SQS; muda só o endereço.
- Com o ElasticMQ, o cliente não assina as chamadas, e nenhuma credencial existe na máquina.
- As filas e a DLQ ficam em `infra/elasticmq/elasticmq.conf`, o mesmo arquivo para o Compose e para os testes de integração. Na AWS, a infraestrutura cria as filas; o serviço só descobre o endereço.

## Alternativas consideradas

**LocalStack atual, com token.** Emula também os outros serviços da AWS. Mas exige conta e um segredo na máquina e na CI, o plano grátis é só para uso não comercial, e a imagem pesa mais.

**LocalStack 4.x, a última versão sem token.** Sem conta, mas parado numa versão sem correções, que vai se afastando do SQS e do SDK.

**Filas criadas pelo próprio serviço ao subir.** Dispensaria o arquivo de configuração, mas daria ao serviço uma permissão que ele não deve ter na AWS, e o comportamento local seria diferente do da nuvem.

## Consequências

Positivas:

- Nenhuma conta nem segredo para rodar o projeto ou a CI.
- Emulador leve (sem JVM) e com licença Apache 2.0.
- A fila do teste é a mesma da máquina: o mesmo arquivo de configuração, com a DLQ e o número de tentativas.

Negativas e limites aceitos:

- **Só o SQS.** Se outro serviço da AWS precisar de emulador local, a escolha volta à mesa.
- **O ElasticMQ não é o SQS.** Diferenças de comportamento fora da API, como limites de vazão e atrasos de entrega, só aparecem no ambiente da AWS.
