// PSP falso: o meio de pagamento externo, lento e instável de propósito, num serviço à parte.
// Assim o webhook chega por HTTP de verdade, e nos testes de falha dá para deixá-lo lento ou fora do ar.

plugins {
    id("ingressos.spring-service")
}

dependencies {
    implementation(libs.spring.boot.starter.webmvc)
    implementation(libs.spring.boot.starter.validation)

    integrationTestImplementation(libs.spring.boot.starter.webmvc.test)
}
