package br.com.ingressos.ratelimit;

import java.net.Inet6Address;
import java.net.InetAddress;
import java.util.Arrays;
import java.util.HexFormat;

/** De onde vem o pedido, para contar por endereço. */
public final class ClientNetwork {

    private static final int IPV6_NETWORK_BYTES = 8;

    private ClientNetwork() {
    }

    /**
     * O endereço que identifica quem chama. No IPv6, cada casa recebe uma rede inteira (/64), e o computador escolhe o
     * resto: contar pelo endereço completo deixaria trocar de identidade a cada pedido.
     *
     * @param address o endereço da conexão, e nunca um cabeçalho que o próprio cliente escreve
     */
    public static String of(String address) {
        try {
            InetAddress ip = InetAddress.ofLiteral(address);
            return ip instanceof Inet6Address
                    ? HexFormat.of().formatHex(Arrays.copyOf(ip.getAddress(), IPV6_NETWORK_BYTES))
                    : ip.getHostAddress();
        } catch (IllegalArgumentException e) {
            return address;
        }
    }
}
