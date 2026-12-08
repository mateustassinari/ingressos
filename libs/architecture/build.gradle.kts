// Regras de arquitetura (ArchUnit) compartilhadas pelos serviços.

plugins {
    id("ingressos.java-library")
}

dependencies {
    // api: quem usa as regras também precisa do ArchUnit para rodá-las.
    api(libs.archunit.junit6)

    // Só para as classes de exemplo que violam as regras de propósito.
    testImplementation(libs.spring.context)
}
