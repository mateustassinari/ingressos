// Módulo de catálogo do principal: eventos, sessões, setores, mapas e lotes.
// Um subprojeto por módulo: a fronteira com os outros módulos é checada na compilação.

plugins {
    id("ingressos.java-library")
}

dependencies {
    // api: Money e OrganizationId aparecem nos tipos públicos do catálogo.
    api(project(":libs:shared"))
}
