package it.jobtracker.kairo;

import com.fasterxml.jackson.databind.*;
import java.io.IOException;
import java.net.URI;
import java.net.http.*;
import java.nio.file.*;
import java.time.*;
import java.util.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class KairoClient {
    private static final Logger log = LoggerFactory.getLogger(KairoClient.class);
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(15)).build();
    private final ObjectMapper json = new ObjectMapper();
    private final URI base;
    private final String key;
    private final Duration timeout;

    public record Status(String status, int sent, int failed, List<String> missingOfferIds) {
        public boolean hasIssues() {
            return failed > 0 || !missingOfferIds.isEmpty() || status.contains("FAIL") || status.equals("ERROR");
        }
    }

    public record Scan(String scanId, String source, String completedAt, List<String> newOfferIds, int newOffers) {
        static Scan create(String source, List<String> ids, Instant end) {
            return new Scan(UUID.randomUUID().toString(), source, end.truncatedTo(java.time.temporal.ChronoUnit.SECONDS)
                    .toString(), List.copyOf(ids), ids.size());
        }
    }

    static KairoClient configured() throws IOException {
        var props = new Properties();
        var file = Path.of("src/main/resources/kairo.env");
        if (System.getenv("KAIRO_API_KEY") == null && Files.exists(file)) {
            try (var reader = Files.newBufferedReader(file)) { props.load(reader); }
        }
        var url = baseUrl(System.getenv(), props);
        return new KairoClient(URI.create(url), setting(props, "KAIRO_API_KEY", ""),
                Duration.ofSeconds(Long.parseLong(setting(props, "KAIRO_TIMEOUT_SECONDS", "120"))));
    }

    static String baseUrl(Map<String, String> env, Properties props) {
        for (var name : List.of("KAIRO_API_UR", "KAIRO_API_URL")) {
            var value = env.getOrDefault(name, "").strip();
            if (!value.isEmpty()) return value;
        }
        for (var name : List.of("KAIRO_API_UR", "KAIRO_API_URL")) {
            var value = unquote(props.getProperty(name, "").strip());
            if (!value.isBlank()) return value;
        }
        throw new IllegalArgumentException("Configura KAIRO_API_UR");
    }

    private static String setting(Properties props, String name, String fallback) {
        var value = System.getenv().getOrDefault(name, props.getProperty(name, fallback)).strip();
        if (value.isBlank()) return fallback;
        return unquote(value);
    }

    private static String unquote(String value) {
        return value.replaceFirst("^([\"'])(.*)\\1$", "$2");
    }

    KairoClient(URI base, String key, Duration timeout) {
        if (key.isBlank() || !key.matches("[!-~]+")) throw new IllegalArgumentException("KAIRO_API_KEY non valida");
        if (base.getHost() == null || base.getUserInfo() != null ||
                !("https".equals(base.getScheme()) || ("http".equals(base.getScheme()) && "127.0.0.1".equals(base.getHost()))))
            throw new IllegalArgumentException("KAIRO_API_UR richiede HTTPS");
        if (timeout.isNegative() || timeout.isZero()) throw new IllegalArgumentException("Timeout non valido");
        this.base = base.resolve("/api/v1/scans/");
        this.key = key;
        this.timeout = timeout;
    }

    void submit(Scan scan) throws IOException {
        var payload = json.writeValueAsBytes(scan);
        var request = request("completed").header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofByteArray(payload)).build();
        var response = send(request, payload, scan.source());
        if (response.statusCode() != 202 && response.statusCode() != 200) throw error(response);
        // Il chiamante registra la presa in carico prima della GET.
    }

    Status lookup(String id, String source) throws IOException {
        var response = send(request(UUID.fromString(id).toString()).GET().build(), null, source);
        if (response.statusCode() != 200) throw error(response);
        JsonNode node;
        try { node = json.readTree(response.body()); }
        catch (IOException e) { throw new IOException("JSON Kairo non valido"); }
        if (node == null || !id.equals(node.path("scanId").asText()) ||
                !node.path("status").asText().matches("[A-Z_]{1,40}") ||
                !node.path("missingOfferIds").isArray() || !node.path("sent").isInt() || !node.path("failed").isInt())
            throw new IOException("Risposta Kairo incoerente");
        var missing = new ArrayList<String>();
        node.get("missingOfferIds").forEach(item -> missing.add(item.asText()));
        return new Status(node.get("status").asText(), node.get("sent").intValue(),
                node.get("failed").intValue(), missing);
    }

    private HttpRequest.Builder request(String path) {
        return HttpRequest.newBuilder(base.resolve(path)).timeout(timeout).header("Authorization", "Bearer " + key);
    }

    private IOException error(HttpResponse<?> response) {
        return new IOException("Kairo " + response.request().method() + " HTTP " + response.statusCode());
    }

    // Mostra solo i campi del contratto. Una risposta di errore può contenere credenziali.
    private String safeBody(byte[] bytes) {
        if (bytes == null || bytes.length == 0) return "(nessuno)";
        try {
            var body = json.readTree(bytes);
            if (body == null || !body.isObject()) return "(body omesso)";
            var safe = json.createObjectNode();
            body.fields().forEachRemaining(field -> {
                var value = field.getValue();
                boolean allowed = switch (field.getKey()) {
                    case "scanId" -> value.isTextual() && value.asText().matches("[a-fA-F0-9-]{36}");
                    case "source", "status" -> value.isTextual() && value.asText().matches("[A-Z_]{1,40}");
                    case "completedAt" -> value.isTextual() && value.asText().matches("[0-9TZ:.+-]+");
                    case "newOffers", "sent", "failed" -> value.isIntegralNumber();
                    case "newOfferIds", "missingOfferIds" -> validIds(value);
                    default -> false;
                };
                if (allowed) safe.set(field.getKey(), value);
            });
            if (safe.size() < body.size()) safe.put("_campiOmessi", body.size() - safe.size());
            return safe.toString().replace(key, "[omesso]");
        } catch (IOException e) {
            return "(body non JSON omesso)";
        }
    }

    private boolean validIds(JsonNode values) {
        if (!values.isArray()) return false;
        for (var id : values) {
            if (!id.isTextual() || !id.asText().matches("(?:intesa|unicredit|bper|fineco|bancobpm|credem|iccrea|cassa_centrale|sparkasse|bnl|banca_ifis|mediobanca|banca_piemonte|mediolanum|aidexa|cherry_bank|deutsche_bank|citi|ing|barclays)-[0-9]+|banca_profilo-[a-f0-9]{8}(?:-[a-f0-9]{4}){3}-[a-f0-9]{12}")) return false;
        }
        return true;
    }

    private HttpResponse<byte[]> send(HttpRequest request, byte[] payload, String source) throws IOException {
        var path = request.uri().getPath();
        var body = safeBody(payload);
        try {
            for (int attempt = 0; ; attempt++) {
                log.info("[{}] [KAIRO] → {} {} | tentativo {}/3 | Content-Type: {} | body: {}",
                        source, request.method(), path, attempt + 1,
                        request.headers().firstValue("Content-Type").orElse("-"), body);
                long start = System.nanoTime();
                try {
                    var r = http.send(request, HttpResponse.BodyHandlers.ofByteArray());
                    log.info("[{}] [KAIRO] ← {} {} | HTTP {} | {} ms | body: {}", source, request.method(), path,
                            r.statusCode(), (System.nanoTime() - start) / 1_000_000, safeBody(r.body()));
                    if (attempt == 2 || (r.statusCode() < 500 && r.statusCode() != 429)) return r;
                } catch (IOException e) {
                    log.warn("[{}] [KAIRO] {} {} | {} | {} ms", source, request.method(), path,
                            e.getClass().getSimpleName(), (System.nanoTime() - start) / 1_000_000);
                    if (attempt == 2) throw new IOException("Kairo non raggiungibile");
                }
                Thread.sleep(1000L << attempt);
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("Richiesta Kairo interrotta");
        }
    }
}
