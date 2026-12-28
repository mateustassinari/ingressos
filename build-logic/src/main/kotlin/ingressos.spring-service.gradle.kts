// Convenção para os serviços que rodam como aplicação Spring Boot.

import org.springframework.boot.gradle.tasks.bundling.BootJar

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

// Separa o jar do serviço em build/app: o programa e, em lib/, as bibliotecas. É assim que o serviço deve rodar.
// Direto do jar único, a primeira leva de pedidos pode travar o serviço para sempre: quem lê os jars de dentro do jar é
// um leitor do Spring Boot com uma trava, e uma virtual thread que espera uma classe carregar não cede a sua vez.
// simulation/fresh-start.sh repete o problema.
val unpack = tasks.register<JavaExec>("unpack") {
    group = "build"
    description = "Desempacota o serviço em build/app, pronto para rodar."
    val app = layout.buildDirectory.dir("app")
    val folder = app.get().asFile
    classpath = files(tasks.named<BootJar>("bootJar"))
    mainClass = "org.springframework.boot.loader.launch.JarLauncher"
    systemProperty("jarmode", "tools")
    args("extract", "--destination", folder.path)
    outputs.dir(app)
    // Uma biblioteca que saiu do projeto não pode ficar na pasta.
    doFirst { folder.deleteRecursively() }
}

tasks.named("assemble") { dependsOn(unpack) }
