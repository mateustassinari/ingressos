package br.com.ingressos.inventory.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/** Liga as tarefas agendadas (a expiração das reservas). */
@Configuration(proxyBeanMethods = false)
@EnableScheduling
class SchedulingConfig {
}
