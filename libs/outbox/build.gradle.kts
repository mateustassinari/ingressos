// Outbox transacional e registro de mensagens já processadas (ADR 12).
// Usado por todo serviço que publica ou consome eventos de domínio.

plugins {
    id("ingressos.java-library")
}

dependencies {
    // api: os serviços montam o publicador com o KafkaTemplate e o JdbcClient deles.
    api(libs.spring.kafka)
    api(libs.spring.jdbc)
    implementation(libs.slf4j.api)
    // O evento leva o rastro de quem o gravou (ADR 15).
    implementation(project(":libs:telemetry"))

    integrationTestImplementation(project(":libs:testing"))
    integrationTestImplementation(libs.spring.boot.starter.jdbc)
    integrationTestImplementation(libs.spring.boot.starter.kafka)
    integrationTestImplementation(libs.spring.boot.starter.flyway)
    integrationTestImplementation(libs.flyway.database.postgresql)
    integrationTestRuntimeOnly(libs.postgresql)
}
