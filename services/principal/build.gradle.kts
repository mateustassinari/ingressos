plugins {
    id("ingressos.spring-service")
}

dependencies {
    // Módulos do monolito modular: cada um é um subprojeto com a própria fronteira.
    implementation(project(":services:principal:catalog"))

    implementation(libs.spring.boot.starter.webmvc)
    // O tratamento de erros conhece as exceções de banco (conflito de versão, índice único).
    implementation(libs.spring.boot.starter.data.jpa)
    // Documentação interativa da API em /swagger-ui.html, gerada a partir dos controllers.
    implementation(libs.springdoc.openapi.webmvc.ui)
    runtimeOnly(libs.postgresql)

    integrationTestImplementation(project(":libs:testing"))
    integrationTestImplementation(libs.spring.boot.starter.webmvc.test)
}
