plugins {
    id("ingressos.spring-service")
}

dependencies {
    implementation(project(":libs:shared"))

    implementation(libs.spring.boot.starter.webmvc)
    implementation(libs.spring.boot.starter.validation)
    // Confere o token de login sozinha, com a chave pública da Identidade (ADR 8).
    implementation(libs.spring.boot.starter.security.oauth2.resource.server)
    // SQL explícito com JdbcClient: a posição, o índice único e o evento ficam visíveis no código (ADR 6).
    implementation(libs.spring.boot.starter.jdbc)
    implementation(libs.spring.boot.starter.flyway)
    implementation(libs.flyway.database.postgresql)
    // Consome os eventos do catálogo e publica os da fila (ADR 12).
    implementation(project(":libs:outbox"))
    // Quantas vezes por minuto cada conta pode perguntar.
    implementation(project(":libs:rate-limit"))
    implementation(libs.spring.boot.starter.kafka)
    // Para de perguntar ao fornecedor da verificação humana quando ele cai (ADR 7).
    implementation(libs.resilience4j.circuitbreaker)
    runtimeOnly(libs.postgresql)
    // Rastros, métricas e o aviso de pronto (ADR 15).
    implementation(project(":libs:telemetry"))

    integrationTestImplementation(project(":libs:testing"))
    integrationTestImplementation(libs.spring.boot.starter.webmvc.test)
}
