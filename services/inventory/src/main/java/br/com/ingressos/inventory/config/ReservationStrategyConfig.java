package br.com.ingressos.inventory.config;

import br.com.ingressos.inventory.adapter.persistence.JdbcHolds;
import br.com.ingressos.inventory.adapter.persistence.NaiveSeatReservations;
import br.com.ingressos.inventory.adapter.persistence.PostgresSeatReservations;
import br.com.ingressos.inventory.application.SeatReservations;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.simple.JdbcClient;

/**
 * Escolhe a estratégia de reserva pela propriedade {@code inventory.reservation.strategy}.
 * Todas ficam disponíveis para serem medidas lado a lado; valor desconhecido impede o serviço de subir.
 */
@Configuration(proxyBeanMethods = false)
class ReservationStrategyConfig {

    @Bean
    SeatReservations seatReservations(@Value("${inventory.reservation.strategy}") String strategy, JdbcClient jdbc,
            JdbcHolds holds) {
        return switch (strategy) {
            case "postgres" -> new PostgresSeatReservations(jdbc, holds);
            case "naive" -> new NaiveSeatReservations(jdbc, holds);
            default -> throw new IllegalStateException("Estratégia de reserva desconhecida: " + strategy);
        };
    }
}
