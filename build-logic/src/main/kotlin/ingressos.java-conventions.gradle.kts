// Convenção para todo subprojeto Java: serviços e bibliotecas.

import net.ltgt.gradle.errorprone.CheckSeverity
import net.ltgt.gradle.errorprone.errorprone

plugins {
    java
    `jvm-test-suite`
    id("net.ltgt.errorprone")
}

group = "br.com.ingressos"

java {
    toolchain {
        languageVersion = JavaLanguageVersion.of(25)
    }
}

val libs = extensions.getByType<VersionCatalogsExtension>().named("libs")

dependencies {
    // BOM do Spring Boot como plataforma nativa do Gradle (ADR 11):
    // fixa a versão das bibliotecas sem o plugin io.spring.dependency-management.
    implementation(platform(libs.findLibrary("spring-boot-bom").get()))

    // Anotações de nulidade (@Nullable) usadas pelo NullAway.
    implementation(libs.findLibrary("jspecify").get())

    // Error Prone: checagens extras do compilador; NullAway é uma delas.
    errorprone(libs.findLibrary("errorprone-core").get())
    errorprone(libs.findLibrary("nullaway").get())

    // Versões mínimas de dependências indiretas com vulnerabilidade publicada. O cliente Kafka traz as
    // duas para descomprimir mensagens: lz4-java (GHSA-mcr4-qmvw-px4g e outras, corrigidas na 1.11.4) e
    // snappy-java (GHSA-gwq9-9ffj-mvrv e outras, corrigidas na 1.1.10.9).
    constraints {
        implementation(libs.findLibrary("lz4-java").get()) {
            because("vulnerabilidades publicadas até a 1.11.3")
        }
        implementation(libs.findLibrary("snappy-java").get()) {
            because("vulnerabilidades publicadas até a 1.1.10.8")
        }
    }

    testImplementation(libs.findLibrary("junit-jupiter").get())
    testImplementation(libs.findLibrary("assertj-core").get())
    testRuntimeOnly(libs.findLibrary("junit-platform-launcher").get())
}

// Duas suítes de teste:
// - test: rápida, sem Docker nem Spring. Roda com `./gradlew test`.
// - integrationTest: com Spring e Testcontainers, em src/integrationTest. Roda no `./gradlew build`.
testing {
    suites {
        register<JvmTestSuite>("integrationTest") {
            dependencies {
                implementation(project())
            }
        }
    }
}

// A suíte de integração herda tudo o que os testes rápidos usam (JUnit, AssertJ, BOM, dependências do código).
configurations.named("integrationTestImplementation") {
    extendsFrom(configurations.testImplementation.get())
}
configurations.named("integrationTestRuntimeOnly") {
    extendsFrom(configurations.testRuntimeOnly.get())
}

tasks.named<Test>("integrationTest") {
    // Se os testes rápidos falharem, nem sobe container.
    shouldRunAfter(tasks.test)
}

tasks.named("check") {
    dependsOn(tasks.named("integrationTest"))
}

tasks.withType<JavaCompile>().configureEach {
    options.encoding = "UTF-8"
    // Nomes dos parâmetros no bytecode: o Spring usa para ligar parâmetros sem anotação.
    options.compilerArgs.add("-parameters")

    options.errorprone {
        disableWarningsInGeneratedCode = true
        // Nulidade checada na compilação: no código de br.com.ingressos, tudo é não nulo
        // por padrão, e o que pode ser nulo precisa de @Nullable. Erro, não aviso.
        check("NullAway", CheckSeverity.ERROR)
        option("NullAway:AnnotatedPackages", "br.com.ingressos")
        option("NullAway:JSpecifyMode", "true")
        // Entidades JPA têm construtor vazio obrigatório e campos preenchidos pelo Hibernate:
        // ficam fora da análise. O domínio, que é onde a nulidade importa, continua checado.
        option("NullAway:ExcludedClassAnnotations", "jakarta.persistence.Entity,jakarta.persistence.Embeddable")
    }
}

// Nos testes, NullAway desligado: testes passam null de propósito para provar validações.
tasks.withType<JavaCompile>().matching { it.name != "compileJava" }.configureEach {
    options.errorprone.check("NullAway", CheckSeverity.OFF)
}

tasks.withType<Test>().configureEach {
    useJUnitPlatform()
    // Cada JVM de teste com heap limitado: a máquina tem pouca RAM.
    maxHeapSize = "512m"
}
