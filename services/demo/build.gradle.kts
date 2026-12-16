plugins {
    id("ingressos.spring-service")
}

dependencies {
    // Serve a página e fala com o principal e com as duas instalações do Inventário por HTTP.
    implementation(libs.spring.boot.starter.webmvc)

    integrationTestImplementation(libs.spring.boot.starter.webmvc.test)
}
