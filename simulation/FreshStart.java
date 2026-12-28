import java.io.IOException;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;

/**
 * Liga o principal do zero e manda a primeira leva de cadastros toda junta. Os três jeitos de ligar rodam ao mesmo
 * tempo, nas mesmas condições. Chamado por fresh-start.sh.
 */
class FreshStart {

    /** Muito acima do normal, que é de um a poucos segundos: sem resposta até aqui, o serviço travou. */
    private static final int PATIENCE_MILLIS = 10_000;

    /** Como o serviço é ligado. {@code ready} é a mensagem do log que diz que ele está pronto. */
    enum Form {
        PACKED("libs", 8080, "Started PrincipalApplication", "--warm-up.enabled=false"),
        UNPACKED("app", 8180, "Started PrincipalApplication", "--warm-up.enabled=false"),
        WARMED("app", 8280, "Aquecido", "--warm-up.enabled=true");

        final Path folder;
        final int port;
        final String ready;
        final String option;
        final Path log = Path.of("simulation/build/fresh-start-" + label() + ".log");

        Form(String folder, int port, String ready, String option) {
            this.folder = Path.of("services/principal/build", folder);
            this.port = port;
            this.ready = ready;
            this.option = option;
        }

        String label() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    public static void main(String[] args) throws Exception {
        int rounds = Integer.parseInt(args[0]);
        int people = Integer.parseInt(args[1]);
        try (var all = Executors.newFixedThreadPool(Form.values().length)) {
            var results = new ArrayList<Future<String>>();
            for (Form form : Form.values()) {
                results.add(all.submit(() -> measure(form, rounds, people)));
            }
            for (var result : results) {
                System.out.println(result.get());
            }
        }
    }

    private static String measure(Form form, int rounds, int people) throws Exception {
        var millis = new ArrayList<Long>();
        for (int round = 1; round <= rounds; round++) {
            long time = firstRequests(form, people);
            if (time >= 0) {
                millis.add(time);
            }
            System.out.printf("%s %d: %s%n", form.label(), round, time < 0 ? "travou" : time + " ms");
        }
        millis.sort(null);
        return "%s: travou %d de %d; nas outras, %s".formatted(form.label(), rounds - millis.size(), rounds,
                millis.isEmpty() ? "-" : "de %d a %d ms".formatted(millis.getFirst(), millis.getLast()));
    }

    /** Quanto a leva inteira levou, em milissegundos, ou -1 se o serviço travou. */
    private static long firstRequests(Form form, int people) throws Exception {
        Process service = start(form);
        var connections = new ArrayList<Socket>();
        try {
            waitUntilReady(service, form);
            // Conexões abertas e pedidos prontos antes: o disparo leva poucos milissegundos.
            var requests = new ArrayList<byte[]>();
            for (int i = 0; i < people; i++) {
                connections.add(connect(form.port));
                requests.add(registration());
            }
            forget(form.folder);
            long start = System.nanoTime();
            for (int i = 0; i < people; i++) {
                connections.get(i).getOutputStream().write(requests.get(i));
            }
            for (Socket connection : connections) {
                String status = status(connection);
                if (!status.contains(" 201")) {
                    throw new IllegalStateException("Cadastro recusado: " + status);
                }
            }
            return TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start);
        } catch (SocketTimeoutException _) {
            return -1;
        } finally {
            service.destroyForcibly().waitFor();
            for (Socket connection : connections) {
                connection.close();
            }
        }
    }

    private static Process start(Form form) throws IOException {
        var java = Path.of(System.getProperty("java.home"), "bin", "java").toString();
        var builder = new ProcessBuilder(java, "-Xmx512m", "-jar", form.folder.resolve("principal.jar").toString(),
                "--spring.profiles.active=dev", "--server.port=" + form.port, form.option)
                .redirectErrorStream(true).redirectOutput(form.log.toFile());
        // Todos os cadastros saem do mesmo endereço.
        builder.environment().put("IDENTITY_LIMITS_REGISTRATIONS_LIMIT", "1000000");
        return builder.start();
    }

    private static void waitUntilReady(Process service, Form form) throws Exception {
        for (int i = 0; i < 600 && service.isAlive(); i++) {
            if (Files.readString(form.log).contains(form.ready)) {
                // Um primeiro pedido simples, como o de quem confere se o serviço está no ar.
                try (var connection = connect(form.port)) {
                    var request = "GET /v3/api-docs HTTP/1.1\r\nHost: localhost\r\n\r\n";
                    connection.getOutputStream().write(request.getBytes(StandardCharsets.US_ASCII));
                    status(connection);
                }
                return;
            }
            Thread.sleep(100);
        }
        throw new IllegalStateException("O principal não subiu: veja " + form.log);
    }

    /** Tira os jars da memória do sistema: as próximas classes virão do disco, como num servidor novo. */
    private static void forget(Path folder) throws Exception {
        try (var files = Files.walk(folder)) {
            for (Path jar : files.filter(Files::isRegularFile).toList()) {
                new ProcessBuilder("dd", "if=" + jar, "iflag=nocache", "count=0", "status=none").inheritIO().start()
                        .waitFor();
            }
        }
    }

    private static Socket connect(int port) throws IOException {
        var connection = new Socket("127.0.0.1", port);
        connection.setSoTimeout(PATIENCE_MILLIS);
        return connection;
    }

    /** A primeira linha da resposta, como {@code HTTP/1.1 201}. */
    private static String status(Socket connection) throws IOException {
        return new String(connection.getInputStream().readNBytes(13), StandardCharsets.US_ASCII);
    }

    private static byte[] registration() {
        var body = """
                {"name": "Ana Exemplo", "email": "%s@exemplo.com", "password": "Aa!%s", "cpf": "%s"}
                """.formatted(UUID.randomUUID(), UUID.randomUUID(), cpf());
        return ("POST /accounts HTTP/1.1\r\nHost: localhost\r\nContent-Type: application/json\r\nContent-Length: "
                + body.length() + "\r\n\r\n" + body).getBytes(StandardCharsets.US_ASCII);
    }

    /** Um CPF ao acaso com os dígitos verificadores certos. */
    private static String cpf() {
        var digits = new ArrayList<Integer>();
        // Sem o 9, para não cair nos que a verificação falsa recusa.
        ThreadLocalRandom.current().ints(9, 0, 9).forEach(digits::add);
        for (int check = 0; check < 2; check++) {
            int sum = 0;
            for (int i = 0; i < digits.size(); i++) {
                sum += digits.get(i) * (digits.size() + 1 - i);
            }
            digits.add(sum * 10 % 11 % 10);
        }
        var text = new StringBuilder();
        digits.forEach(text::append);
        return text.toString();
    }
}
