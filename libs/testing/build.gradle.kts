// Apoio aos testes de integração dos serviços: containers prontos, com as mesmas imagens do Compose.

plugins {
    id("ingressos.java-library")
}

dependencies {
    // api: quem usa libs/testing também enxerga o Testcontainers.
    api(libs.testcontainers.postgresql)
    api(libs.testcontainers.junit.jupiter)

    integrationTestRuntimeOnly(libs.postgresql)
}
