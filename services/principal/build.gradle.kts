plugins {
    id("ingressos.spring-service")
}

dependencies {
    // Módulos do monolito modular: cada um é um subprojeto com a própria fronteira.
    implementation(project(":services:principal:catalog"))
    implementation(project(":services:principal:checkout"))
    implementation(project(":services:principal:identity"))
    implementation(project(":services:principal:payment"))

    implementation(libs.spring.boot.starter.webmvc)
    // Confere o token de login em cada pedido (ADR 8).
    implementation(libs.spring.boot.starter.security.oauth2.resource.server)
    // O tratamento de erros conhece as exceções de banco (conflito de versão, índice único).
    implementation(libs.spring.boot.starter.data.jpa)
    // Publicador do outbox: lê a tabela messaging.outbox e envia ao Redpanda (ADR 12).
    implementation(project(":libs:outbox"))
    implementation(project(":libs:rate-limit"))
    implementation(libs.spring.boot.starter.kafka)
    // Diz se o serviço está no ar e pronto para receber gente (/actuator/health).
    implementation(libs.spring.boot.starter.actuator)
    // Rastros e métricas em OpenTelemetry (ADR 15).
    implementation(libs.spring.boot.starter.opentelemetry)
    // Documentação interativa da API em /swagger-ui.html, gerada a partir dos controllers.
    implementation(libs.springdoc.openapi.webmvc.ui)
    runtimeOnly(libs.postgresql)

    integrationTestImplementation(project(":libs:testing"))
    integrationTestImplementation(libs.spring.boot.starter.webmvc.test)
}
