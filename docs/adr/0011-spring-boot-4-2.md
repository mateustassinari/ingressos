# ADR 11: Spring Boot 4.2, com a versão num lugar só

**Status:** Aceita em 28/11/2026

## Contexto

Os serviços Java dos ingressos (`queue`, `inventory` e `principal`) precisam de uma versão do Spring Boot antes do primeiro código.

Características que pesam na escolha:

- **Java 25** é a versão dos projetos novos.
- **A observabilidade é uma etapa inteira do projeto.** Traces e métricas seguidos por todos os serviços contam a favor de uma versão com bom suporte a OpenTelemetry.
- **Versão nova tem bugs.** Uma versão .0 recém-lançada costuma ter correções nos primeiros patches.
- **Monorepo com vários serviços.** A versão precisa ficar num lugar só, para nenhum serviço ficar para trás ou usar uma versão diferente das bibliotecas compartilhadas.

As versões candidatas eram o **Spring Boot 4.2**, a mais recente, sobre o Spring Framework 7.1, e o **4.1**, mais madura.

## Decisão

**Todos os serviços Java usam o Spring Boot 4.2.x, com a versão declarada num lugar só.**

- **A versão fica no catálogo de versões do Gradle** (`gradle/libs.versions.toml`), junto com as demais bibliotecas. Os plugins de convenção do `build-logic` leem o catálogo; nenhum subprojeto declara versão própria.
- **As dependências do Spring são gerenciadas pelo BOM do Spring Boot como plataforma nativa do Gradle** (`platform(...)`), sem o plugin `io.spring.dependency-management`. Num build com vários subprojetos e plugins de convenção, a plataforma nativa é o mecanismo do próprio Gradle e evita uma segunda forma de resolver versões.
- **Atualização de patch é manual.** Quando sai um patch (4.2.1, 4.2.2…), a troca é um PR que muda uma linha do catálogo e passa pela suíte completa.

## Alternativas consideradas

**Spring Boot 4.1.** Mais maduro, com o ecossistema já alinhado. Mas o projeto nasceria uma versão atrás, com uma migração para o 4.2 já contratada, e sem as convenções semânticas do OpenTelemetry que a etapa de observabilidade vai usar.

**Uma versão diferente por serviço.** Mostraria a independência dos microsserviços: um serviço poderia subir de versão sem esperar os outros. Mas as bibliotecas compartilhadas do monorepo teriam de funcionar com duas versões, e o build ficaria mais complexo sem ganho real num sistema mantido por uma pessoa.

**Plugin `io.spring.dependency-management`.** É o que o Spring Initializr gera e funciona bem num projeto único. Em vários subprojetos, soma uma segunda forma de resolver versões à do Gradle, e o comportamento fica mais difícil de prever.

**Atualização automática por PR (Dependabot ou Renovate).** Mantém o projeto em dia sem esforço, mas abre PRs que precisam ser revisados num ritmo que não é o do projeto. Com poucas dependências, conferir à mão é suficiente.

## Consequências

Positivas:

- O projeto nasce na versão mais recente, sem migração já contratada.
- As convenções semânticas do OpenTelemetry do 4.2 ficam disponíveis para a etapa de observabilidade.
- O código já nasce com o `RestClient`, sem usar o `RestTemplate`, deprecado no 4.2.
- Uma linha muda a versão de todos os serviços.

Negativas e limites aceitos:

- **Começar numa .0.** Bugs da versão nova aparecem aqui; a correção vem por patch, não por migração.
- **Bibliotecas de terceiros podem demorar** a declarar compatibilidade com o 4.2. Se uma delas travar, a versão dela fica fixada no catálogo com o motivo anotado.
- **Atualização manual depende de lembrar.** Patches de segurança podem passar despercebidos entre uma conferência e outra.
