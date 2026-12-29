// Rastros e métricas iguais em todos os serviços (ADR 15): o que é enviado, para onde e o que fica de fora.
// Cada serviço importa a configuração com spring.config.import: classpath:telemetry.yml

plugins {
    id("ingressos.java-library")
}

dependencies {
    // api: cada serviço monta os clientes HTTP dele a partir do TracedHttp.
    api(libs.spring.web)
    api(libs.spring.boot.starter.opentelemetry)
    // Diz se o serviço está no ar e pronto para receber gente (/actuator/health).
    api(libs.spring.boot.starter.actuator)
    // Os números da venda só contam o que o banco confirmou.
    implementation(libs.spring.tx)
    // Só os serviços com API têm servidor web; a Notificação não tem.
    compileOnly(libs.jakarta.servlet.api)

    testImplementation(libs.spring.boot.starter.webmvc.test)
    testImplementation(libs.spring.boot.starter.webmvc)
}
