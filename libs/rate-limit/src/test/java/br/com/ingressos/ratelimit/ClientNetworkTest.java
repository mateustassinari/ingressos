package br.com.ingressos.ratelimit;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class ClientNetworkTest {

    @Test
    void ipv4IsTheWholeAddress() {
        assertThat(ClientNetwork.of("203.0.113.7")).isEqualTo("203.0.113.7").isNotEqualTo(ClientNetwork.of("203.0.113.8"));
        assertThat(ClientNetwork.of("::ffff:203.0.113.7")).as("IPv4 dentro de IPv6").isEqualTo("203.0.113.7");
    }

    /** Uma casa troca o fim do endereço IPv6 quando quiser; a rede, não. */
    @Test
    void ipv6IsTheNetwork() {
        String home = ClientNetwork.of("2001:db8:1:2:aaaa::1");

        assertThat(ClientNetwork.of("2001:db8:1:2:bbbb::9")).isEqualTo(home);
        assertThat(ClientNetwork.of("2001:db8:1:3:aaaa::1")).isNotEqualTo(home);
    }

    @Test
    void anythingElseIsKeptAsItIs() {
        assertThat(ClientNetwork.of("unknown")).isEqualTo("unknown");
    }
}
