// Convenção para os serviços que rodam como aplicação Spring Boot.

plugins {
    id("ingressos.java-conventions")
    id("org.springframework.boot")
}

val libs = extensions.getByType<VersionCatalogsExtension>().named("libs")

dependencies {
    implementation(libs.findLibrary("spring-boot-starter").get())
    testImplementation(libs.findLibrary("spring-boot-starter-test").get())
    // Regras de arquitetura (ArchUnit) que todo serviço precisa cumprir.
    testImplementation(project(":libs:architecture"))
}
