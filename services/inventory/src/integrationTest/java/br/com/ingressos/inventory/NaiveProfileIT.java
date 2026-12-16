package br.com.ingressos.inventory;

import static org.assertj.core.api.Assertions.assertThat;

import br.com.ingressos.inventory.adapter.persistence.NaiveSeatReservations;
import br.com.ingressos.inventory.application.SeatReservations;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationContext;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.kafka.config.KafkaListenerEndpointRegistry;
import org.springframework.test.context.ActiveProfiles;

/**
 * O perfil {@code naive}: a segunda instalação do Inventário, com a reserva ingênua, estoque num schema
 * próprio, grupo de consumo próprio e sem publicar eventos.
 */
@InventoryIntegrationTest
@ActiveProfiles("naive")
class NaiveProfileIT {

    @Autowired
    private ApplicationContext context;

    @Autowired
    private JdbcClient jdbc;

    @Autowired
    private KafkaListenerEndpointRegistry listeners;

    @Test
    void reservesWithTheNaiveStrategy() {
        assertThat(context.getBean(SeatReservations.class)).isInstanceOf(NaiveSeatReservations.class);
    }

    @Test
    void keepsItsStockInTheNaiveSchema() {
        assertThat(jdbc.sql("SELECT current_schema()").query(String.class).single()).isEqualTo("naive");
        assertThat(jdbc.sql("""
                SELECT count(*) FROM information_schema.tables
                WHERE table_schema = 'naive' AND table_name IN ('seat', 'hold', 'flyway_schema_history')
                """).query(Long.class).single()).isEqualTo(3);
    }

    @Test
    void readsTheCatalogInItsOwnConsumerGroup() {
        assertThat(listeners.getListenerContainers())
                .isNotEmpty()
                .allSatisfy(container -> assertThat(container.getGroupId()).isEqualTo("inventory-naive"));
    }

    @Test
    void doesNotPublishEvents() throws ClassNotFoundException {
        // Pelo nome da classe, que é do pacote do agendamento: se ela mudar de nome, o teste quebra em vez de passar.
        Class<?> job = Class.forName("br.com.ingressos.inventory.adapter.scheduling.OutboxPublishingJob");
        assertThat(context.getBeanNamesForType(job)).isEmpty();
    }
}
