package br.com.ingressos.queue.config;

import br.com.ingressos.queue.application.CallingSettings;
import br.com.ingressos.queue.domain.CallingPace;
import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
class CallingConfig {

    @Bean
    CallingSettings callingSettings(@Value("${queue.calling.people-per-second}") int peoplePerSecond,
            @Value("${queue.calling.presence-window}") Duration presenceWindow,
            @Value("${queue.calling.second-chance-after}") int secondChanceAfter,
            AdmissionProperties admission) {
        return new CallingSettings(new CallingPace(peoplePerSecond), presenceWindow, admission.validity(),
                secondChanceAfter);
    }
}
