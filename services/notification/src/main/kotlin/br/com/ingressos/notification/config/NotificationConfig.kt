package br.com.ingressos.notification.config

import br.com.ingressos.notification.adapter.sqs.EmailQueueUrl
import java.net.URI
import java.time.Clock
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import software.amazon.awssdk.auth.credentials.AnonymousCredentialsProvider
import software.amazon.awssdk.regions.Region
import software.amazon.awssdk.services.sqs.SqsClient

@Configuration(proxyBeanMethods = false)
class NotificationConfig {

    @Bean
    fun clock(): Clock = Clock.systemUTC()

    /**
     * Com endereço próprio (o ElasticMQ local), o cliente não assina as chamadas: o emulador não confere
     * credencial, e nenhuma chave precisa existir na máquina. Sem endereço, usa as credenciais padrão da
     * AWS (variáveis de ambiente ou o papel da máquina).
     */
    @Bean(destroyMethod = "close")
    fun sqsClient(properties: SqsProperties): SqsClient {
        val builder = SqsClient.builder().region(Region.of(properties.region))
        val endpoint = properties.endpoint
        if (!endpoint.isNullOrBlank()) {
            builder.endpointOverride(URI.create(endpoint))
                .credentialsProvider(AnonymousCredentialsProvider.create())
        }
        return builder.build()
    }

    /** A fila é criada pela infraestrutura; o serviço só descobre o endereço. Se ela não existir, nem sobe. */
    @Bean
    fun emailQueueUrl(sqs: SqsClient, properties: EmailQueueProperties): EmailQueueUrl =
        EmailQueueUrl(sqs.getQueueUrl { it.queueName(properties.name) }.queueUrl())
}
