// Notificação: lê os eventos do Redpanda, decide quais viram e-mail e usa o SQS como fila de trabalho
// (ADR 12). Em Kotlin; os outros serviços não sabem de e-mail.

plugins {
    id("ingressos.kotlin-service")
}

dependencies {
    implementation(libs.spring.boot.starter.jdbc)
    implementation(libs.spring.boot.starter.flyway)
    implementation(libs.spring.boot.starter.kafka)
    // Só os nomes dos cabeçalhos de evento (event-id, event-type, event-version): o contrato com quem publica.
    implementation(project(":libs:outbox"))
    // JSON sem o servidor web: o serviço não tem API, só consome o tópico e a fila.
    implementation(libs.spring.boot.starter.jackson)
    // Lê e escreve JSON em classes do Kotlin (data class, parâmetros não nulos).
    implementation(libs.jackson.module.kotlin)
    // Cliente oficial do SQS. O mesmo código fala com o ElasticMQ local e com o SQS da AWS.
    implementation(platform(libs.aws.sdk.bom))
    implementation(libs.aws.sdk.sqs)
    implementation(libs.flyway.database.postgresql)
    runtimeOnly(libs.postgresql)
    // Rastros, métricas e o aviso de pronto (ADR 15).
    implementation(project(":libs:telemetry"))

    integrationTestImplementation(project(":libs:testing"))
}

tasks.named<Test>("integrationTest") {
    // As filas do teste são as mesmas do Compose.
    systemProperty("elasticmq.config", rootProject.file("infra/elasticmq/elasticmq.conf").absolutePath)
}
