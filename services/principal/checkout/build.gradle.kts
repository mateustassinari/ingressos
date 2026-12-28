// Módulo de checkout do principal: pedido e saga do pagamento (ADR 3).
// Pronto para ser extraído: fala com os outros módulos só pelo pacote api ou por eventos.

plugins {
    id("ingressos.java-library")
}

dependencies {
    api(project(":libs:shared"))
    // OrderPaid e RefundIssued saem pelo outbox do principal (ADR 12).
    implementation(project(":libs:outbox"))
    // Clientes HTTP que aparecem no rastro (ADR 15).
    implementation(project(":libs:telemetry"))

    implementation(libs.spring.boot.starter.webmvc)
    implementation(libs.spring.boot.starter.validation)
    implementation(libs.spring.boot.starter.data.jpa)
    // Migrações do schema checkout, em src/main/resources/db/migration/checkout.
    implementation(libs.spring.boot.starter.flyway)
    implementation(libs.flyway.database.postgresql)

    // Testes do cliente HTTP do Inventário sem subir nada (MockRestServiceServer).
    testImplementation(libs.spring.boot.starter.test)
}
