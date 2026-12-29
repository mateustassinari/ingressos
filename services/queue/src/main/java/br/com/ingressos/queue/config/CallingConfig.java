package br.com.ingressos.queue.config;

import br.com.ingressos.queue.application.CallingSettings;
import br.com.ingressos.queue.domain.CallingPace;
import br.com.ingressos.queue.domain.CallingRamp;
import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
class CallingConfig {

    @Bean
    CallingSettings callingSettings(@Value("${queue.calling.people-per-second}") int peoplePerSecond,
            @Value("${queue.calling.ramp.start-people-per-second}") int rampStart,
            @Value("${queue.calling.ramp.increase}") int rampIncrease,
            @Value("${queue.calling.ramp.step}") Duration rampStep,
            @Value("${queue.calling.presence-window}") Duration presenceWindow,
            @Value("${queue.calling.second-chance-after}") int secondChanceAfter,
            @Value("${queue.calling.people-per-ticket}") int peoplePerTicket,
            AdmissionProperties admission) {
        return new CallingSettings(new CallingPace(peoplePerSecond),
                new CallingRamp(rampStart, rampIncrease, rampStep), presenceWindow, admission.validity(),
                secondChanceAfter, peoplePerTicket);
    }
}
