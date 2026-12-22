package br.com.ingressos.principal.identity.adapter.security;

import br.com.ingressos.principal.identity.domain.AccountId;
import br.com.ingressos.principal.identity.domain.Cpf;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Map;
import java.util.stream.Collectors;
import javax.crypto.Cipher;
import javax.crypto.Mac;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * Cifra o CPF (AES-256-GCM) e calcula o código de busca (HMAC-SHA-256), com chaves separadas (ADR 8).
 *
 * <p>O id da conta entra na cifra como dado autenticado: um CPF cifrado copiado para a linha de outra conta
 * não abre.
 */
public final class CpfCipher {

    private static final String AES_GCM = "AES/GCM/NoPadding";
    private static final int KEY_BYTES = 32;
    private static final int IV_BYTES = 12;
    private static final int TAG_BITS = 128;

    private final SecureRandom random = new SecureRandom();
    private final String activeKeyId;
    private final Map<String, SecretKey> encryptionKeys;
    private final SecretKey lookupKey;

    /**
     * Prepara as chaves.
     *
     * @param activeKeyId a chave que cifra os CPFs novos; as outras só abrem os antigos
     * @throws IllegalArgumentException se faltar uma chave ou ela não tiver 32 bytes: o serviço não sobe
     */
    public CpfCipher(String activeKeyId, Map<String, byte[]> encryptionKeys, byte[] lookupKey) {
        if (!encryptionKeys.containsKey(activeKeyId)) {
            throw new IllegalArgumentException("Falta a chave ativa do CPF: " + activeKeyId);
        }
        this.activeKeyId = activeKeyId;
        this.encryptionKeys = encryptionKeys.entrySet().stream()
                .collect(Collectors.toUnmodifiableMap(Map.Entry::getKey, entry -> key(entry.getValue(), "AES")));
        this.lookupKey = key(lookupKey, "HmacSHA256");
    }

    /** O CPF cifrado e o identificador da chave usada. */
    @SuppressWarnings("ArrayRecordComponent")
    public record EncryptedCpf(byte[] content, String keyId) {
    }

    public EncryptedCpf encrypt(Cpf cpf, AccountId account) {
        byte[] iv = new byte[IV_BYTES];
        random.nextBytes(iv);
        try {
            Cipher cipher = cipher(Cipher.ENCRYPT_MODE, activeKeyId, iv, account);
            byte[] encrypted = cipher.doFinal(cpf.digits().getBytes(StandardCharsets.US_ASCII));
            return new EncryptedCpf(ByteBuffer.allocate(IV_BYTES + encrypted.length).put(iv).put(encrypted).array(),
                    activeKeyId);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("Não foi possível cifrar o CPF", e);
        }
    }

    public Cpf decrypt(EncryptedCpf encrypted, AccountId account) {
        try {
            ByteBuffer content = ByteBuffer.wrap(encrypted.content());
            byte[] iv = new byte[IV_BYTES];
            content.get(iv);
            byte[] text = new byte[content.remaining()];
            content.get(text);
            byte[] digits = cipher(Cipher.DECRYPT_MODE, encrypted.keyId(), iv, account).doFinal(text);
            return new Cpf(new String(digits, StandardCharsets.US_ASCII));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("Não foi possível abrir o CPF da conta " + account.value(), e);
        }
    }

    /** Sempre igual para o mesmo CPF: serve para procurar e para o índice único. */
    public byte[] lookupCode(Cpf cpf) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(lookupKey);
            return mac.doFinal(cpf.digits().getBytes(StandardCharsets.US_ASCII));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("Não foi possível calcular o código do CPF", e);
        }
    }

    private Cipher cipher(int mode, String keyId, byte[] iv, AccountId account) throws GeneralSecurityException {
        SecretKey key = encryptionKeys.get(keyId);
        if (key == null) {
            throw new IllegalStateException("Chave do CPF desconhecida: " + keyId);
        }
        Cipher cipher = Cipher.getInstance(AES_GCM);
        cipher.init(mode, key, new GCMParameterSpec(TAG_BITS, iv));
        cipher.updateAAD(account.value().toString().getBytes(StandardCharsets.US_ASCII));
        return cipher;
    }

    private static SecretKey key(byte[] bytes, String algorithm) {
        if (bytes.length != KEY_BYTES) {
            throw new IllegalArgumentException("Cada chave do CPF precisa ter " + KEY_BYTES + " bytes");
        }
        return new SecretKeySpec(bytes, algorithm);
    }
}
