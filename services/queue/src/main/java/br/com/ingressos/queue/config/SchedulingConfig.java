package br.com.ingressos.queue.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/** Liga as tarefas agendadas (o outbox, a chamada das pessoas e a limpeza dos tokens usados). */
@Configuration(proxyBeanMethods = false)
@EnableScheduling
class SchedulingConfig {
}
