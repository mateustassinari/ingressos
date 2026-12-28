// Módulo de Pagamento do principal: a camada anticorrupção do PSP (ADR 3).
// Implementa a porta de pagamento do Checkout e avisa o resultado pela porta do Checkout; o modelo do
// PSP (status em texto, ids dele, webhook) não passa daqui.

plugins {
    id("ingressos.java-library")
}

dependencies {
    api(project(":libs:shared"))
    // Só o pacote api do Checkout: PaymentGateway e PaymentResults.
    implementation(project(":services:principal:checkout"))
    // Webhooks já processados (ProcessedEvents) e o outbox do principal.
    implementation(project(":libs:outbox"))
    // Clientes HTTP que aparecem no rastro (ADR 15).
    implementation(project(":libs:telemetry"))

    // Circuit breaker nas chamadas ao PSP (ADR 10).
    implementation(libs.resilience4j.circuitbreaker)
    implementation(libs.spring.boot.starter.webmvc)
    implementation(libs.spring.boot.starter.data.jpa)
    implementation(libs.spring.boot.starter.flyway)
    implementation(libs.flyway.database.postgresql)

    // Testes do cliente HTTP do PSP sem subir nada (MockRestServiceServer).
    testImplementation(libs.spring.boot.starter.test)
}
