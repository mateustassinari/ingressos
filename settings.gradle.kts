pluginManagement {
    // Plugins de convenção: a configuração de build compartilhada pelos subprojetos.
    includeBuild("build-logic")
}

plugins {
    // Baixa o JDK da toolchain (Java 25) quando a máquina não tem.
    id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
}

dependencyResolutionManagement {
    // Repositórios só aqui: nenhum subprojeto declara os seus.
    repositoriesMode = RepositoriesMode.FAIL_ON_PROJECT_REPOS
    repositories {
        mavenCentral()
    }
}

rootProject.name = "ingressos"

include(
    "services:queue",
    "services:inventory",
    "services:principal",
    "services:principal:catalog",
    "services:principal:checkout",
    "libs:architecture",
    "libs:outbox",
    "libs:shared",
    "libs:testing",
)
