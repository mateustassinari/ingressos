package br.com.ingressos.telemetry;

import java.util.HashSet;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * O que pode sair do serviço em texto (ADR 15). É a segunda proteção: a primeira é não escrever dado da pessoa no
 * registro. Pega o que tem um formato conhecido; um nome ou uma senha solta no meio da frase, não.
 */
final class SafeText {

    private static final String MASK = "***";
    /** Basta para achar a causa, e um registro gigante custa caro para guardar. */
    private static final int MAX_FRAMES = 40;

    /** O Postgres cita a linha ou o valor que deu problema: {@code Detail: Key (email)=(...) already exists.} */
    private static final Pattern DATABASE_DETAIL = Pattern.compile("(?m)(\\bDetail:|\\bDetalhe:).*$");
    /** Um JWT: o login ou o passe da fila. */
    private static final Pattern TOKEN = Pattern.compile("\\beyJ[\\w-]+(?:\\.[\\w-]*){1,2}");
    private static final Pattern BEARER = Pattern.compile("(?i)\\b(bearer) +[^\\s,;\"']+");
    private static final Pattern EMAIL = Pattern.compile("[^\\s@<>()\\[\\]{}\"',;:=]+@[^\\s@<>()\\[\\]{}\"',;:=]+");
    /** Onze números juntos podem ser outra coisa, mas na dúvida não saem. */
    private static final Pattern CPF = Pattern.compile("(?<![\\w.-])\\d{3}\\.?\\d{3}\\.?\\d{3}-?\\d{2}(?![\\w-])");

    private SafeText() {
    }

    /** O texto com e-mail, CPF, token e detalhe do banco trocados por {@code ***}. */
    static String mask(String text) {
        String safe = text;
        if (safe.contains("Deta")) {
            safe = DATABASE_DETAIL.matcher(safe).replaceAll("$1 " + MASK);
        }
        if (safe.contains("eyJ")) {
            safe = TOKEN.matcher(safe).replaceAll(MASK);
        }
        safe = BEARER.matcher(safe).replaceAll("$1 " + MASK);
        if (safe.indexOf('@') >= 0) {
            safe = EMAIL.matcher(safe).replaceAll(MASK);
        }
        return CPF.matcher(safe).replaceAll(MASK);
    }

    /**
     * O tipo de cada erro e onde ele aconteceu, sem a mensagem: ela pode citar o valor que deu problema. A pilha com as
     * mensagens continua no registro local do serviço.
     */
    static String stackTrace(Throwable error) {
        var text = new StringBuilder();
        Set<Throwable> seen = new HashSet<>();
        for (Throwable current = error; current != null && seen.add(current); current = current.getCause()) {
            text.append(text.isEmpty() ? "" : "Caused by: ").append(current.getClass().getName()).append('\n');
            StackTraceElement[] frames = current.getStackTrace();
            for (int i = 0; i < Math.min(frames.length, MAX_FRAMES); i++) {
                text.append("\tat ").append(frames[i]).append('\n');
            }
            if (frames.length > MAX_FRAMES) {
                text.append("\t... mais ").append(frames.length - MAX_FRAMES).append('\n');
            }
        }
        return text.toString();
    }
}
