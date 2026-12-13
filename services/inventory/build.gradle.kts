plugins {
    id("ingressos.spring-service")
}

dependencies {
    implementation(project(":libs:shared"))

    implementation(libs.spring.boot.starter.webmvc)
    implementation(libs.spring.boot.starter.validation)
    // SQL explícito com JdbcClient: o lock (ou a falta dele) fica visível no código.
    implementation(libs.spring.boot.starter.jdbc)
    implementation(libs.spring.boot.starter.flyway)
    // Consome os eventos do catálogo e guarda os já processados (ADR 12).
    implementation(project(":libs:outbox"))
    implementation(libs.spring.boot.starter.kafka)
    implementation(libs.flyway.database.postgresql)
    runtimeOnly(libs.postgresql)

    integrationTestImplementation(project(":libs:testing"))
    integrationTestImplementation(libs.spring.boot.starter.webmvc.test)
}
