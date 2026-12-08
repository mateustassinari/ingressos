// Tipos de valor compartilhados por todos os contextos: dinheiro, ids e erro de regra de negócio.
// É o "shared kernel" do DDD: um pedaço pequeno do modelo que vários contextos aceitam compartilhar.
// Java puro: nenhuma dependência além do JDK e das anotações de nulidade.

plugins {
    id("ingressos.java-library")
}
