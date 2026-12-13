// Módulo de catálogo do principal: eventos, sessões, setores, mapas e lotes.
// Um subprojeto por módulo: a fronteira com os outros módulos é checada na compilação.

plugins {
    id("ingressos.java-library")
}

dependencies {
    // api: Money e OrganizationId aparecem nos tipos públicos do catálogo.
    api(project(":libs:shared"))
    // Eventos do catálogo saem pelo outbox (ADR 12).
    implementation(project(":libs:outbox"))

    implementation(libs.spring.boot.starter.webmvc)
    implementation(libs.spring.boot.starter.validation)
    implementation(libs.spring.boot.starter.data.jpa)
    // Migrações do schema catalog, em src/main/resources/db/migration/catalog.
    implementation(libs.spring.boot.starter.flyway)
    implementation(libs.flyway.database.postgresql)
}
