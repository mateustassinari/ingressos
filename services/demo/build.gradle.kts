plugins {
    id("ingressos.spring-service")
}

dependencies {
    // Serve a página e fala com o principal e com as duas instalações do Inventário por HTTP.
    implementation(libs.spring.boot.starter.webmvc)
    // Assina os tokens dos compradores simulados, como a Fila faria (ADR 14).
    implementation(libs.spring.security.oauth2.jose)

    integrationTestImplementation(libs.spring.boot.starter.webmvc.test)
}
