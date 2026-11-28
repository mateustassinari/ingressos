// Convenção para todo subprojeto Java: serviços e bibliotecas.

plugins {
    java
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

    testImplementation(libs.findLibrary("junit-jupiter").get())
    testImplementation(libs.findLibrary("assertj-core").get())
    testRuntimeOnly(libs.findLibrary("junit-platform-launcher").get())
}

tasks.withType<JavaCompile>().configureEach {
    options.encoding = "UTF-8"
    // Nomes dos parâmetros no bytecode: o Spring usa para ligar parâmetros sem anotação.
    options.compilerArgs.add("-parameters")
}

tasks.withType<Test>().configureEach {
    useJUnitPlatform()
    // Cada JVM de teste com heap limitado: a máquina tem pouca RAM.
    maxHeapSize = "512m"
}
