package it.jobtracker.telegram;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.assertj.core.api.Assertions.*;

class TelegramClientTest {
    @Test
    void readsQuotedTokenAndPrefersEnvironment(@TempDir Path dir) throws Exception {
        var file = dir.resolve("telegram-credentials.env");
        assertThat(TelegramClient.loadToken("123:env", file)).isEqualTo("123:env");
        Files.writeString(file, "TELEGRAM_BOT_TOKEN=\"123:file\"");
        assertThat(TelegramClient.loadToken(null, file)).isEqualTo("123:file");
    }

    @Test
    void checksBotAndPostsMessagesWithoutLeakingSecrets() throws Exception {
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        var sent = new AtomicReference<byte[]>();
        server.createContext("/", exchange -> {
            var path = exchange.getRequestURI().getPath();
            var data = exchange.getRequestBody().readAllBytes();
            if (path.endsWith("/sendMessage")) sent.set(data);
            var result = switch (path) {
                case "/bot123:test/getMe" -> "{\"username\":\"KairoJobsBot\"}";
                case "/bot123:test/getUpdates" -> "[]";
                case "/bot123:test/sendMessage" -> "{\"message_id\":1}";
                default -> null;
            };
            var bytes = (result == null ? "{\"ok\":false}" : "{\"ok\":true,\"result\":" + result + "}").getBytes();
            exchange.sendResponseHeaders(result == null ? 401 : 200, bytes.length);
            try (var out = exchange.getResponseBody()) { out.write(bytes); }
        });
        server.start();
        try {
            var base = URI.create("http://127.0.0.1:" + server.getAddress().getPort());
            var client = new TelegramClient(base, "123:test");
            client.check();
            client.sendMessage(5000000000L, "Ciao 👋");
            var body = new ObjectMapper().readTree(sent.get());
            assertThat(body.get("chat_id").longValue()).isEqualTo(5000000000L);
            assertThat(body.get("text").asText()).isEqualTo("Ciao 👋");
            assertThatThrownBy(() -> new TelegramClient(base, "123:secret").getMe())
                    .hasMessageContaining("401").hasMessageNotContaining("secret");
        } finally {
            server.stop(0);
        }
    }
}
