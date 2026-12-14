// Convenção para os serviços escritos em Kotlin. Herda a dos serviços Spring Boot (Java 25, BOM,
// suítes de teste, ArchUnit) e acrescenta o compilador do Kotlin.
//
// O Error Prone e o NullAway olham só o código Java e não rodam aqui: no Kotlin, o próprio tipo
// separa o que pode ser nulo (String?) do que não pode (String), e o compilador recusa o resto.

import org.jetbrains.kotlin.gradle.dsl.KotlinJvmProjectExtension

plugins {
    id("ingressos.spring-service")
    id("org.jetbrains.kotlin.jvm")
    // Abre as classes anotadas com Spring (@Component, @Configuration...): no Kotlin, toda classe
    // é final por padrão, e o Spring precisa estendê-las para criar os proxies.
    id("org.jetbrains.kotlin.plugin.spring")
}

val libs = extensions.getByType<VersionCatalogsExtension>().named("libs")

dependencies {
    // O Spring usa reflexão do Kotlin para ler construtores e parâmetros opcionais.
    implementation(libs.findLibrary("kotlin-reflect").get())
}

configure<KotlinJvmProjectExtension> {
    compilerOptions {
        allWarningsAsErrors = true
        // Anotações de nulidade das bibliotecas Java (JSpecify, Spring) valem como tipos do Kotlin.
        freeCompilerArgs.add("-Xjsr305=strict")
    }
    // A suíte de integração enxerga o que é internal no código principal, como os testes rápidos.
    target.compilations.named("integrationTest") {
        associateWith(target.compilations.getByName("main"))
    }
}
