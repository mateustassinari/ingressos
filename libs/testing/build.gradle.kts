// Apoio aos testes de integração dos serviços: containers prontos, com as mesmas imagens do Compose.

plugins {
    id("ingressos.java-library")
}

dependencies {
    // api: quem usa libs/testing também enxerga o Testcontainers e o apoio do Spring.
    api(libs.testcontainers.postgresql)
    api(libs.testcontainers.redpanda)
    api(libs.testcontainers.junit.jupiter)
    api(libs.spring.boot.testcontainers)
    api(libs.spring.boot.test)

    integrationTestRuntimeOnly(libs.postgresql)
}
