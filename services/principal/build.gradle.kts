plugins {
    id("ingressos.spring-service")
}

dependencies {
    // Módulos do monolito modular: cada um é um subprojeto com a própria fronteira.
    implementation(project(":services:principal:catalog"))
}
