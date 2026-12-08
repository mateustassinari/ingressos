plugins {
    id("ingressos.spring-service")
}

dependencies {
    implementation(project(":libs:shared"))

    implementation(libs.spring.boot.starter.webmvc)
    implementation(libs.spring.boot.starter.validation)
    // SQL explícito com JdbcClient: o lock (ou a falta dele) fica visível no código.
    implementation(libs.spring.boot.starter.jdbc)
    implementation(libs.spring.boot.starter.flyway)
    implementation(libs.flyway.database.postgresql)
    runtimeOnly(libs.postgresql)

    integrationTestImplementation(project(":libs:testing"))
    integrationTestImplementation(libs.spring.boot.starter.webmvc.test)
}
