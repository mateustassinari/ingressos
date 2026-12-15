package br.com.ingressos.principal.payment.adapter.web;

import java.nio.charset.StandardCharsets;
import java.security.InvalidKeyException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Duration;
import java.util.HexFormat;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/**
 * Confere a assinatura do webhook do PSP: {@code t=<horário>,v1=<HMAC-SHA256 de "horário.corpo">}.
 *
 * <ul>
 *   <li><b>Quem mandou:</b> só quem tem o segredo consegue produzir a assinatura certa para este corpo.
 *   <li><b>Corpo intacto:</b> mudar um byte do corpo muda a assinatura.
 *   <li><b>Recente:</b> uma assinatura mais velha que a tolerância é recusada, para ninguém reenviar um
 *       webhook antigo capturado no caminho.
 * </ul>
 *
 * <p>A comparação é feita em tempo constante ({@link MessageDigest#isEqual}), para o tempo da resposta
 * não revelar quantos caracteres da assinatura estavam certos.
 */
public class WebhookSignatureVerifier {

    private final String secret;
    private final Duration tolerance;
    private final Clock clock;

    /** @throws IllegalArgumentException se o segredo estiver vazio: o serviço não sobe sem ele */
    public WebhookSignatureVerifier(String secret, Duration tolerance, Clock clock) {
        if (secret.isBlank()) {
            throw new IllegalArgumentException(
                    "Segredo do webhook do PSP vazio: defina PSP_WEBHOOK_SECRET (na máquina local, use o perfil dev)");
        }
        this.secret = secret;
        this.tolerance = tolerance;
        this.clock = clock;
    }

    public boolean isValid(String header, String body) {
        Long timestamp = null;
        String signature = null;
        for (String part : header.split(",", -1)) {
            String[] pair = part.strip().split("=", 2);
            if (pair.length != 2) {
                return false;
            }
            switch (pair[0]) {
                case "t" -> timestamp = parse(pair[1]);
                case "v1" -> signature = pair[1];
                default -> {
                    // Outras versões de assinatura são ignoradas.
                }
            }
        }
        if (timestamp == null || signature == null) {
            return false;
        }
        if (!isRecent(timestamp)) {
            return false;
        }
        byte[] expected = sign(secret, timestamp, body).getBytes(StandardCharsets.UTF_8);
        return MessageDigest.isEqual(expected, signature.getBytes(StandardCharsets.UTF_8));
    }

    /** A assinatura de um corpo: o que o PSP calcula do lado dele. */
    static String sign(String secret, long epochSeconds, String body) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            byte[] hmac = mac.doFinal((epochSeconds + "." + body).getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hmac);
        } catch (NoSuchAlgorithmException | InvalidKeyException e) {
            throw new IllegalStateException("HMAC-SHA256 indisponível", e);
        }
    }

    /**
     * Conta em segundos, sem converter para {@code Instant}: um horário fora da faixa do {@code Instant}
     * lançaria exceção, e qualquer um, sem assinatura válida, provocaria um erro 500 em vez de 401.
     */
    private boolean isRecent(long timestamp) {
        long now = clock.instant().getEpochSecond();
        long limit = tolerance.toSeconds();
        return timestamp >= now - limit && timestamp <= now + limit;
    }

    private static Long parse(String value) {
        try {
            return Long.parseLong(value);
        } catch (NumberFormatException e) {
            return -1L;
        }
    }
}
