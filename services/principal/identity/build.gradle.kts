// Módulo de Identidade do principal: conta com CPF verificado e login (ADR 8).
// O CPF não sai daqui: os outros módulos e serviços conhecem só o id da conta, que vai no token.

plugins {
    id("ingressos.java-library")
}

dependencies {
    api(project(":libs:shared"))
    // Quantas contas criar e quantas senhas errar.
    implementation(project(":libs:rate-limit"))

    // Assinatura e conferência do token (JWT), com a biblioteca Nimbus que ele traz, e o bcrypt das senhas.
    implementation(libs.spring.security.oauth2.jose)
    implementation(libs.spring.security.crypto)
    implementation(libs.spring.boot.starter.webmvc)
    implementation(libs.spring.boot.starter.validation)
    implementation(libs.spring.boot.starter.data.jpa)
    // Migrações do schema identity, em src/main/resources/db/migration/identity.
    implementation(libs.spring.boot.starter.flyway)
    implementation(libs.flyway.database.postgresql)

    testImplementation(libs.spring.boot.starter.test)
}
