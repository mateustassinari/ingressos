# Plano de domínio — Plataforma de ingressos para eventos de alta demanda

> Resultado da modelagem DDD.
> Este documento guarda o **porquê** do domínio: veredito, subdomínios, modelo tático, fluxos, trade-offs e perguntas em aberto. A referência do dia a dia fica em [`domain/`](domain/): [glossário](domain/glossario.md) (termos e nomes no código), [mapa de contextos](domain/context-map.md) e [eventos](domain/eventos.md).

---

## 1. Resumo e veredito sobre DDD

- **Problema / usuários:** ticketeira **multi-produtor** (do stand-up de 200 lugares ao festival de 7 dias). Compradores e titulares verificados por CPF; organizações produtoras com papéis; equipe da plataforma com papéis e dupla aprovação.
- **Core domain:** **aguentar o pico com justiça**: sala de espera por ordem de chegada, alocação de estoque sem duplicidade e limites por CPF que tornam o cambismo caro.
- **Veredito:** **DDD estratégico completo + tático pesado só no core (Fila e Inventário)**. O restante é apoio com tático leve (módulos bem separados, pouca cerimônia).
- **Por quê:**
  - A linguagem tem disputas reais que viraram bug em potencial durante a entrevista: *evento* × *sessão*, *esgotado agora* × *esgotado para sempre*, *CPF do comprador* × *CPF do titular*, três sentidos de *cancelado*.
  - O core tem invariantes de consistência forte sob concorrência extrema (assento único, capacidade, limites por CPF, virada exata do lote), estados com relógio (reserva, chamada da fila, aceite) e compensação (saga com o PSP).
  - Catálogo, repasse, notificação e acesso são majoritariamente cadastro + regras pontuais: DDD tático completo neles seria custo sem retorno.

---

## 2. Linguagem ubíqua

Os termos, o significado de cada um, o contexto em que valem e o nome no código estão no [glossário](domain/glossario.md).

---

## 3. Subdomínios

| Subdomínio | Tipo | Estratégia | Justificativa |
| --- | --- | --- | --- |
| Fila virtual e anti-cambismo de negócio | **Core** | Construir | É a definição de justiça da plataforma (ordem de chegada, 1 posição por CPF, segunda chance, esgotado calculado) |
| Alocação de estoque e reserva | **Core** | Construir | Invariantes "agora" sob disputa extrema; é o que o teste de carga mede |
| Catálogo e aprovação | Supporting | Construir (CRUD + regras) | Necessário, sem diferencial; regras pontuais (mapa congelado, lote imutável) |
| Checkout e pedido | Supporting | Construir | Saga com o PSP e arrependimento: regra real, mas padrão de mercado |
| Pagamento | Supporting (integração) | Integrar via ACL | PSP é externo; no projeto, falso e instável de propósito |
| Titularidade e transferência | Supporting | Construir (no v1: ingresso emitido e slot do titular; transferência fora) | Regra específica (aceite, 1×, corte), mas segue o core |
| Check-in | Supporting | Construir (fora do v1: só modelado) | QR dinâmico com validação offline; isolado do resto |
| Repasse | Supporting | Construir, tático leve (fora do v1: só modelado) | Dinheiro e risco de crédito: poucas regras, mas invariantes fortes |
| Verificação humana | Generic | **Comprar** (Turnstile) | Detectar robô é commodity; o diferencial é o que se faz com a identidade (ADR-007) |
| Verificação de identidade (CPF) | Generic | **Integrar** (tipo Serpro), atrás de porta | Feita no cadastro, fora do pico ([ADR 8](adr/0008-identidade-cpf-verificado.md)) |
| Organizações, papéis e acesso | Generic | Construir simples / biblioteca | RBAC por organização; isolamento é requisito de segurança |
| Notificação | Generic | Construir simples (Kotlin + SQS) | Efeito colateral; pode atrasar |
| Suporte e back-office | Generic | Read model (fora do v1: só modelado) | Só leitura; ações sensíveis com dupla aprovação nos donos dos dados |

---

## 4. Bounded contexts e context map

Os contextos, onde cada um roda, as relações entre eles (com o diagrama) e o nível de consistência esperado estão no [mapa de contextos](domain/context-map.md). O estilo da arquitetura (o que é serviço e o que é módulo) e o porquê estão na seção 7.

---

## 5. Modelo tático (por contexto)

### 5.1 Inventário (core)

- **Aggregates**
  - **Assento** (setor numerado): estados `LIVRE → RESERVADO → VENDIDO`, `RESERVADO → LIVRE` (expirou), `VENDIDO → RETIDO_PARA_REABERTURA` (devolvido após a sessão esgotar e a fila acabar) ou `→ LIVRE` (venda aberta).  **Alternativa descartada:** agregado Setor (atomicidade natural para grupos, mas gargalo no pico). → **ADR-002**
  - **EstoqueDoSetor** (setor por capacidade): contador `disponível`, `reservado`, `vendido`. É o **ponto quente** do pico: toda reserva de pista disputa o mesmo registro.
  - **Reserva**: itens obtidos, comprador, titulares indicados, preço travado (lote vigente no momento), prazos e estado.
    `ATIVA → AGUARDANDO_CONFIRMACAO → CONFIRMADA`; `ATIVA → EXPIRADA` (X min); `AGUARDANDO_CONFIRMACAO → EXPIRADA` **só** com recusa do PSP ou prazo longo (ex.: 2 h).
  - **LimitesDaSessão**: contadores por comprador (≤ N) e slots de titular (≤ 1 por CPF), com o lote vigente por setor.
- **Invariantes "agora"** (mesma operação atômica da reserva): assento nunca duplicado; pista nunca acima da capacidade; comprador ≤ N; titular ≤ 1; **virada exata do lote** (a reserva que pega a última vaga do lote 1 faz o lote 2 valer para a seguinte; o preço só sobe).
- **Tensão de modelagem a decidir:** essas invariantes cruzam mais de um agregado (estoque + limites + lote). Opções: (1) uma transação no Postgres sobre vários registros do mesmo serviço, quebrando conscientemente a regra "um agregado por transação"; (2) script atômico no Redis (Lua) com persistência posterior; (3) lock pessimista ou otimista por setor.
- **Value objects:** `Dinheiro`, `CpfVerificado` (valor + hash de busca), `PosicaoDeAssento`, `PrecoTravado`, `JanelaDeTempo`, `TokenDeLiberacao` (validado, nunca emitido aqui).
- **Comandos:** `Reservar(token, itens, titulares)`, `IniciarConfirmacao`, `Confirmar`, `Liberar(motivo)`, `TrocarTitularDoSlot`, `RetirarAssentos (emergência)`.
- **Eventos:** ver [eventos](domain/eventos.md#inventário).
- **Policies:** quando o prazo vence → `ReservaExpirada` e as vagas voltam ao estoque pelo lote vigente; quando há devolução e (sessão esgotada **e** fila encerrada) → `RETIDO_PARA_REABERTURA`.
- **Repositórios / read models:** repositório por agregado; projeção "vagas que ainda podem voltar" publicada para a Fila.

### 5.2 Fila (core)

- **Aggregate:** **FilaDaSessão** (abertura da sala, estado `AGUARDANDO_SALA → SALA_ABERTA → ANDANDO ⇄ PAUSADA → ENCERRADA`, vazão configurada) e **Posição** (conta, ordem, `PENDENTE → AGUARDANDO` quando a verificação humana aprova ou `→ DESCARTADA` quando recusa, `AGUARDANDO → CHAMADA → LIBERADA`, `CHAMADA → RECOLOCADA` (uma vez) → `DESCARTADA`, `AGUARDANDO → ESGOTADO_LIBERADO`).
- **Invariantes:** 1 posição por conta por sessão (agora), o que equivale a 1 por CPF ([ADR 8](adr/0008-identidade-cpf-verificado.md)); só entra na sala conta verificada; só é chamada a posição que passou pela verificação humana; ordem = ordem de chegada à sala; a segunda chance acontece no máximo uma vez.
- **Value objects:** `NumeroDePosicao`, `JanelaDePresenca` (N min), `Recuo` (tamanho do recuo da segunda chance), `TokenDeLiberacao` (assinado, com id da conta, sessão e validade; [ADR 14](adr/0014-token-da-fila-assinado.md)).
- **Comandos:** `AbrirSala`, `EntrarNaSala`, `Reconectar`, `ChamarProximas(n)`, `ConfirmarPresenca`, `Pausar` / `Retomar`, `Encerrar`, `AgendarReabertura`.
- **Eventos:** ver [eventos](domain/eventos.md#fila).
- **Policies:** quando `SaudePspMudou(indisponível)` → `Pausar`; quando a projeção de vagas cai → liberar as posições não plausíveis; antes da posição ser chamada, ausência não custa nada (sem heartbeat).
- **Detalhe técnico:** a Fila protege o Inventário. Os testes medem separadamente a capacidade da Fila (posições) e a do Inventário (reservas/s **com a vazão liberada**).

### 5.3 Catálogo (supporting, tático leve)

- **Aggregates:** **Evento** (`RASCUNHO → SUBMETIDO → APROVADO → (CANCELADO | ADIADO)`; a recusa volta a `RASCUNHO` com o motivo), **Sessão** (setores, mapa, tabela de lotes, abertura da sala e da venda).
- **Regras:** preço é imutável por lote (mudar preço = novo lote) e sobe estritamente de um lote para o outro; todo lote, menos o último, tem gatilho de virada; mapa congelado após a primeira venda no setor, exceto mudança emergencial; a configuração publicada vira snapshot em `SessaoPublicada`. **No v1, nada muda depois de publicar** (nem lote novo).
- **Eventos:** ver [eventos](domain/eventos.md#catálogo).

### 5.4 Checkout (supporting)

- **Aggregate:** **Pedido** (`CRIADO → AGUARDANDO_PAGAMENTO → PAGO → (CANCELADO_POR_ARREPENDIMENTO | ESTORNADO_POR_CANCELAMENTO_DO_EVENTO | REEMBOLSADO_POR_ADIAMENTO)`; `AGUARDANDO_PAGAMENTO → NAO_PAGO` quando o PSP recusa ou a reserva expira no prazo longo).
- **Saga orquestrada** (ADR-003), começando de uma reserva que o cliente já fez no Inventário: iniciar confirmação → cobrar → aguardar confirmação (webhook ou consulta) → confirmar a reserva → `PedidoPago`. Compensação: falha ou recusa do pagamento → liberar a reserva e encerrar o pedido como `NAO_PAGO`. Confirmação do PSP que chega para um pedido `NAO_PAGO` gera estorno automático (`Estorno`), sem mudar o estado do pedido.
- **Regras:** Idempotency-Key em toda chamada externa; o arrependimento vale para o pedido **inteiro**; estornos em massa (cancelamento de evento) são idempotentes e retomáveis.

### 5.5 Pagamento (integração)

- ACL do PSP falso; webhook com assinatura; consumidor idempotente; circuit breaker; publica `SaudePspMudou`.

### 5.6 Titularidade (supporting)

- **Aggregate:** **Ingresso** (`AGUARDANDO_ACEITE → ATIVO → TRANSFERIDO → UTILIZADO`; `AGUARDANDO_ACEITE → SEM_TITULAR` no corte; `ATIVO → AFETADO_POR_EMERGENCIA → (REALOCADO | ESTORNADO)`).
- **Regras:** redirecionar antes do aceite não consome a transferência; transferência no máximo 1×; toda troca de titular passa **antes** por `TrocarTitularDoSlot` no Inventário (síncrono); avisos antes do corte; após o corte, nada muda.

### 5.7 Check-in (supporting)

- Lista congelada por sessão + chave por ingresso para o QR dinâmico (código rotativo assinado, validado offline). Invariante: **o mesmo ingresso não entra duas vezes**. Após o corte, ela é garantida porque o ingresso tem uma única chave e um único titular; entre portões offline, a deduplicação acontece na sincronização (consistência eventual aceita).

### 5.8 Repasse (supporting)

- **Aggregate:** **ContaDoProdutorNoEvento** (vendido, comissão, retido, antecipado, garantias).
- **Invariante "agora":** retido ≥ exposição ao arrependimento; antecipação acima da retenção mínima só com garantia válida; liberação acima de um limite exige **dupla aprovação**.

### 5.9 Identidade, Organizações, Notificação, Suporte (genéricos)

- **Identidade:** conta verificada no **cadastro** (consulta externa fora do pico); CPF cifrado + código com chave secreta para busca ([ADR 8](adr/0008-identidade-cpf-verificado.md)); guarda o resultado da verificação, não a resposta do bureau.
- **Organizações:** RBAC por organização; toda consulta filtra pela organização do usuário (defesa contra IDOR entre organizações).
- **Notificação:** consome os eventos do Redpanda, decide quais viram e-mail e usa o SQS como fila de trabalho, com retry e DLQ.
- **Suporte:** projeções somente leitura; ações sensíveis são comandos nos donos dos dados, com dupla aprovação.

---

## 6. Fluxos principais

### 6.1 Abertura da venda de um show grande

1. `EventoAprovado` → `SessaoPublicada` (snapshot para Fila e Inventário).
2. 9h: `SalaAberta` → `EntrarNaSala` (Turnstile + conta verificada) → `PosicaoAtribuida`.
3. 10h: `ChamarProximas(n)` na vazão configurada → `PosicaoChamada` → presença confirmada → `CompradorLiberado` (token assinado) — ou ausência → `PosicaoRecolocada` → `PosicaoDescartada`.
4. O cliente chama o Inventário direto: `Reservar(token, itens, titulares)` → invariantes "agora" → `ReservaCriada` (pode ser parcial) com preço travado; `LoteVirou` quando for o caso.
5. Checkout: `IniciarConfirmacao` → `ReservaAguardandoConfirmacao` → PSP confirma → `ReservaConfirmada` → `PedidoPago`.
6. `PedidoPago` → ingressos `AGUARDANDO_ACEITE` → titulares aceitam → `ATIVO`; Repasse registra a venda; Notificação envia.
7. Projeção de vagas cai → `PosicoesLiberadasComoEsgotado` → `FilaEncerrada`.

### 6.2 PSP cai no pico

1. Circuit breaker abre → `SaudePspMudou(indisponível)` → `FilaPausada` (ninguém novo é chamado).
2. Reservas em `AGUARDANDO_CONFIRMACAO` **não expiram** até recusa ou prazo longo.
3. PSP volta → confirmações chegam (webhook idempotente) → `FilaRetomada`.

### 6.3 Arrependimento depois do pico

`Arrepender(pedido)` → estorno total → `Liberar` no Inventário → se a venda está aberta, as vagas voltam ao estoque pelo lote vigente; se a sessão esgotou e a fila acabou, `RETIDO_PARA_REABERTURA` → `AgendarReabertura` (nova sala de espera).

### 6.4 Transferência e corte

`Transferir(ingresso, para)` → `TrocarTitularDoSlot` (Inventário checa titular ≤ 1, síncrono) → `TitularDoSlotTrocado` → Ingresso `TRANSFERIDO` + nova chave do QR → no corte, lista congelada para o Check-in; ingressos sem aceite → `SEM_TITULAR`.

---

## 7. Estrutura e integração sugeridas

- **Estilo: híbrido**
  - **Serviços próprios:** `queue` (Fila) e `inventory` (Inventário). Têm perfil de carga diferente do resto e são o que o teste de carga estressa.
  - **Módulo principal (monolito modular):** `catalog`, `checkout`, `payment`, `ticketing` (Titularidade), `checkin`, `payout` (Repasse), `identity`, `access`, `support`. Extração só com motivo **medido**.
  - **`checkout` pronto para extrair:** schema próprio, conversa com os outros módulos só por eventos ou portas (regra no ArchUnit), bulkhead e circuit breaker nas chamadas ao PSP, virtual threads. No teste de carga e falhas, com o PSP lento no Toxiproxy, mede-se se a lentidão vaza para o resto do principal (p99 do Catálogo) contra um limite fixado antes do teste; se vazar, ele vira serviço, com ADR.
  - **Serviço Kotlin:** `notification` (SQS).
- **Comunicação:**
  - Caminho quente (fila → reserva): **sem chamada síncrona entre serviços**; o cliente leva o token assinado direto ao Inventário, que valida localmente e usa o snapshot da configuração.
  - Checkout → Inventário: síncrono, com Idempotency-Key, **depois** da reserva (é uma saga orquestrada, e cada passo precisa de resposta).
  - Titularidade → Inventário: síncrono, fora do pico (consistência forte do titular ≤ 1).
  - Efeitos colaterais: eventos via **outbox → Redpanda** (eventos de domínio) e **SQS** (tarefas de notificação).
- **Consistência esperada:** forte dentro do Inventário e do Repasse; eventual (segundos) para a projeção de esgotado, notificações, suporte e repasse a partir das vendas.

---

## 8. Trade-offs e riscos

| Decisão | Alternativa descartada | Ganho | Custo / risco |
| --- | --- | --- | --- |
| Ordem de chegada na sala | Sorteio na abertura | Coerência com a percepção de justiça do público | A corrida vai para a abertura da sala; o anti-bot fica mais crítico |
| Lote = tabela de preço; estoque é do setor; preço só sobe | Lote como saco de vagas que "desesgota" | Um contador por setor; quem está na frente nunca paga mais | Lote 1 pode fechar com menos que o anunciado ("até 10.000") |
| Virada do lote "agora" | Virada eventual | Preço exato, sem dezenas vendidas abaixo | Mais um contador na operação atômica do pico |
| Agregado Assento + reserva parcial (ADR-002) | Agregado Setor + tudo ou nada | Paralelismo máximo, sem deadlock | Grupos podem ficar separados; a UX precisa avisar bem |
| Reserva não expira com pagamento pendente | Estorno automático | O pagador nunca perde o lugar por culpa do banco | Estoque preso; mitigado pela pausa da fila |
| Fila pausa com o PSP fora | Seguir chamando | Não prende estoque com reservas sem pagamento possível | Fila acoplada à saúde do Pagamento (sinal explícito, por evento) |
| Limites por CPF no Inventário | Consulta síncrona a Checkout/Titularidade | Invariantes "agora" sem chamada no pico | Toda troca de titular passa pelo Inventário |
| Troca de titular síncrona | Evento assíncrono | Sem janela para 2 ingressos no mesmo titular | Acoplamento temporal Titularidade → Inventário (aceito: baixo volume) |
| Sem cancelamento por suspeita após a compra | Revogar e estornar | Sem estado "revogado" nem falso positivo punindo fã | Cambista que passou pela porta fica com o ingresso |
| Transferência 1× e revenda como evolução | Revenda oficial no v1 | Escopo menor | Revenda por fora ainda é possível (1 venda por ingresso) |
| Corte de transferência + lista congelada | Transferência até a portaria | Leitores offline confiáveis | Frustra transferência de última hora |
| Arrependimento só do pedido inteiro | Por ingresso | Menos estados, sem estorno parcial | Para devolver 1 de 4, o caminho é transferir |
| Reabertura anunciada para devoluções após esgotar | Lista de espera / venda direta | Reaproveita a fila, sem conceito novo | Quem esperou na fila original não tem prioridade; vagas ficam paradas |
| Verificação humana comprada | Construir a detecção | Padrão de mercado; foco no que é do negócio | O experimento precisa simular o bot que passou pelo captcha |
| CPF verificado no cadastro + titular com conta | Só dígito verificador / consulta no pico | Limites por CPF significam algo, sem chamada externa no pico | Atrito (o amigo precisa criar conta); base de CPFs é alvo sob LGPD |
| Aprovação de todo evento | Publicação direta para pequenos | Controle de risco (plataforma assume estornos) | Fluxo humano no caminho do artista pequeno |
| Repasse antecipado com retenção + garantia | Repasse depois do evento | Atende grandes produtores | Plataforma carrega risco de crédito; invariante de retenção |
| Híbrido: Fila e Inventário como serviços | Microsserviços completos / monolito | Separação justificada por perfil de carga | Operação distribuída (RAM, tracing, deploy) |

### Riscos menos óbvios

- **Ponto quente da pista:** com capacidade, todas as reservas disputam o mesmo `EstoqueDoSetor` **e** o mesmo lote. Sem cuidado, o lock serializa o pico. Mitigação a medir: Redis atômico ou particionar o contador em "baldes" (sharded counter), com a virada do lote calculada sobre a soma.
- **Transações sobre vários agregados no Inventário:** os invariantes "agora" cruzam estoque, limites e lote. Escolha consciente, não acidente.
- **Projeção de "esgotado" atrasada:** consistência eventual pode liberar como "esgotado" alguém que receberia vaga, ou manter na fila quem não vai receber. A margem de posições plausíveis absorve isso; meça.
- **Estornos em massa:** cancelar um Rock in Rio = centenas de milhares de estornos no PSP instável. Precisa de processamento em lote, idempotente e retomável.
- **LGPD:** CPF e nome de milhões de titulares, lista de entradas e dados de produtores. Minimização, cifragem, retenção definida e acesso de suporte auditado.

---
