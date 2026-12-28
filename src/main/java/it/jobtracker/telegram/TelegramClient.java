package it.jobtracker.telegram;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.HashSet;
import java.util.Map;
import java.util.Properties;

public final class TelegramClient {
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
    private final ObjectMapper json = new ObjectMapper();
    private final URI endpoint;

    TelegramClient(URI base, String token) {
        if (token == null || !token.matches("[0-9]+:[A-Za-z0-9_-]+")) {
            throw new IllegalArgumentException("TELEGRAM_BOT_TOKEN mancante o non valido");
        }
        endpoint = base.resolve("/bot" + token + "/");
    }

    public static TelegramClient configured() throws IOException {
        return new TelegramClient(URI.create("https://api.telegram.org"),
                loadToken(System.getenv("TELEGRAM_BOT_TOKEN"), Path.of("telegram-credentials.env")));
    }

    static String loadToken(String env, Path file) throws IOException {
        if (env != null) return env.strip();
        var props = new Properties();
        try (var reader = Files.newBufferedReader(file)) {
            props.load(reader);
        }
        var token = props.getProperty("TELEGRAM_BOT_TOKEN", "").strip();
        if (token.length() >= 2 && (token.startsWith("\"") || token.startsWith("'"))
                && token.charAt(0) == token.charAt(token.length() - 1)) {
            return token.substring(1, token.length() - 1);
        }
        return token;
    }

    public JsonNode getMe() throws IOException, InterruptedException {
        return call("getMe", Map.of());
    }

    public JsonNode getUpdates() throws IOException, InterruptedException {
        return call("getUpdates", Map.of("timeout", 0));
    }

    public JsonNode sendMessage(long chatId, String text) throws IOException, InterruptedException {
        return call("sendMessage", Map.of("chat_id", chatId, "text", text));
    }

    private JsonNode call(String method, Map<String, ?> params) throws IOException, InterruptedException {
        var request = HttpRequest.newBuilder(endpoint.resolve(method)).timeout(Duration.ofSeconds(20))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofByteArray(json.writeValueAsBytes(params))).build();
        HttpResponse<byte[]> response;
        JsonNode body;
        try {
            response = http.send(request, HttpResponse.BodyHandlers.ofByteArray());
            body = json.readTree(response.body());
        } catch (IOException e) {
            // Le eccezioni HTTP possono contenere il token nel percorso.
            throw new IOException("Telegram " + method + ": errore di rete o risposta illeggibile");
        }
        if (response.statusCode() != 200 || body == null || !body.path("ok").asBoolean() || !body.hasNonNull("result")) {
            throw new IOException("Telegram " + method + ": HTTP " + response.statusCode());
        }
        return body.get("result");
    }

    public void check() throws IOException, InterruptedException {
        var name = getMe().path("username").asText();
        if (!"KairoJobsBot".equalsIgnoreCase(name)) throw new IOException("Bot diverso da @KairoJobsBot");
        System.out.println("Connessione verificata per @" + name);
        var chats = new HashSet<Long>();
        for (var update : getUpdates()) {
            var message = update.path("message");
            var chat = message.path("chat");
            if ("private".equals(chat.path("type").asText()) && chat.path("id").canConvertToLong()
                    && message.path("text").asText().matches("(?i)/start(?:@KairoJobsBot)?(?: .*)?")) {
                chats.add(chat.get("id").longValue());
            }
        }
        System.out.println("Chat private con /start tra gli aggiornamenti restituiti: " + chats.size());
    }
}
