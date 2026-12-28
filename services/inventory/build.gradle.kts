plugins {
    id("ingressos.spring-service")
}

dependencies {
    implementation(project(":libs:shared"))

    implementation(libs.spring.boot.starter.webmvc)
    implementation(libs.spring.boot.starter.validation)
    // Confere sozinho o token da fila, com a chave pública da Fila (ADR 14).
    implementation(libs.spring.security.oauth2.jose)
    // SQL explícito com JdbcClient: o lock (ou a falta dele) fica visível no código.
    implementation(libs.spring.boot.starter.jdbc)
    implementation(libs.spring.boot.starter.flyway)
    // Consome os eventos do catálogo e guarda os já processados (ADR 12).
    implementation(project(":libs:outbox"))
    // Quantas reservas e desistências cada conta pode fazer.
    implementation(project(":libs:rate-limit"))
    implementation(libs.spring.boot.starter.kafka)
    implementation(libs.flyway.database.postgresql)
    runtimeOnly(libs.postgresql)
    // Rastros, métricas e o aviso de pronto (ADR 15).
    implementation(project(":libs:telemetry"))

    integrationTestImplementation(project(":libs:testing"))
    integrationTestImplementation(libs.spring.boot.starter.webmvc.test)
}
