# ADR 1: Domínio de ingressos multi-produtor, com o pico como core

**Status:** Aceita em 24/11/2026

## Contexto

Este sistema existe para exercitar, em Java, os problemas que aparecem quando muita gente disputa o mesmo recurso ao mesmo tempo: concorrência, consistência entre serviços, mensageria, resiliência e observabilidade. O domínio escolhido precisa produzir esses problemas de forma natural, e não forçada.

Características que pesam na escolha:

- **Um pico de disputa real.** Precisa existir um momento em que milhares de pessoas querem o mesmo recurso, para que a concorrência e a capacidade de aguentar carga sejam o problema central.
- **Pagamento com um sistema externo instável.** Consistência entre o que foi reservado e o que foi pago, com estorno e compensação, é a parte em que sistemas distribuídos costumam falhar.
- **Um problema que qualquer leitor reconhece.** Quem abre o repositório deve entender o problema sem uma explicação longa.
- **Um escopo que caiba no tempo disponível.** Um domínio rico demais vira modelagem que nunca chega ao código.
- **Dados simulados.** Não há usuários nem vendas reais; o sistema é exercitado com carga e falhas geradas de propósito.

## Decisão

**O domínio é uma plataforma de venda de ingressos para eventos de alta demanda, com vários produtores vendendo pela mesma plataforma.**

- **O core é "aguentar o pico com justiça":** a sala de espera por ordem de chegada (Fila) e a alocação de estoque sem duplicidade, com limites por CPF (Inventário). É onde ficam as regras que diferenciam a plataforma e as que o teste de carga mede.
- **Modelagem tática completa só no core.** Os demais contextos (catálogo, pedido e pagamento, titularidade, repasse, identidade, acesso, notificação, check-in, suporte) recebem uma modelagem leve: módulos bem separados, com pouca cerimônia.
- **O pagamento é supporting.** A saga com o PSP é trabalhosa e importante, mas segue padrões de mercado; não é o que diferencia uma bilheteria.
- **Multi-produtor desde o modelo.** Organizações produtoras com papéis, aprovação de eventos pela plataforma e repasse ao produtor fazem parte do domínio.
- **Nem tudo é construído na primeira versão:**

| Construído | Mínimo | Só modelado |
| --- | --- | --- |
| Fila, Inventário, Catálogo (com aprovação simples), Checkout, Pagamento, Notificação | Titularidade (ingresso emitido e slot do titular, sem transferência), Identidade (conta e CPF fake atrás de uma porta), Organizações (isolamento básico entre produtoras) | Check-in, Repasse, Suporte, reabertura de vendas, mudança emergencial, transferência |

## Alternativas consideradas

**Ledger ou Pix.** Coloca dinheiro e consistência no centro, mas o pico de disputa pelo mesmo recurso é menos visível: transferências de contas diferentes raramente competem entre si. O problema também é menos reconhecível para quem lê.

**Agendamento de serviço público (documentos, vacinação).** Tem o pico e os robôs disputando vagas, e é um problema que quase todo mundo já viveu. Mas o serviço é gratuito: sem pagamento, somem a saga com o PSP, o webhook e o estorno, que são a parte mais difícil de consistência.

**Marketplace de comida excedente.** Tem pagamento, comissão e repasse ao lojista, mas não tem pico: cada loja oferece poucas unidades, com demanda local. Sem disputa intensa, a fila virtual, o anti-bot e a comparação de estratégias de lock perdem o motivo de existir.

**Bilheteria de um produtor só.** Escopo menor e foco total no pico. Mas perde o isolamento entre organizações, a aprovação de eventos e o repasse, que trazem segurança e dinheiro para o modelo.

**Pagamento como core.** Aproximaria o sistema de uma fintech, mas o que torna uma bilheteria difícil é o pico, não a cobrança. Com o pagamento no centro, a fila e a alocação virariam detalhes.

## Consequências

Positivas:

- O mesmo domínio produz pico, concorrência, saga com sistema externo, mensageria e anti-bot, sem nada forçado.
- O padrão é reconhecível além dos ingressos: agendas públicas, matrículas e promoções relâmpago no varejo têm o mesmo problema de recurso escasso liberado de uma vez.
- O esforço de modelagem fica concentrado onde está a dificuldade.

Negativas e limites aceitos:

- **O domínio é grande.** Doze contextos modelados, dos quais parte fica só no papel; o que é construído e o que não é precisa ficar explícito, como na tabela acima.
- **Dados simulados.** Os números de carga e de robôs vêm de cenários gerados, não de vendas reais.
- **O pagamento é tratado como supporting,** mesmo sendo a parte com mais falhas externas. A dificuldade dele é registrada à parte (ADR 3).
