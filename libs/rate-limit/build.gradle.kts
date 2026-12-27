// Limite de pedidos por pessoa ou por endereço, contado no Redis.
// Usado por quem recebe pedidos direto do público: a Identidade, a Fila e o Inventário.

plugins {
    id("ingressos.java-library")
}

dependencies {
    // api: cada serviço monta o limitador com o StringRedisTemplate dele.
    api(libs.spring.boot.starter.data.redis)
    // A exceção já sabe virar uma resposta 429.
    api(libs.spring.web)

    integrationTestImplementation(project(":libs:testing"))
}
