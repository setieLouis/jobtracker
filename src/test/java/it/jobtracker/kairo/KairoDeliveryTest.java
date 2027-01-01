package it.jobtracker.kairo;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.mongodb.client.MongoClients;
import com.sun.net.httpserver.HttpServer;
import de.bwaldvogel.mongo.MongoServer;
import de.bwaldvogel.mongo.backend.memory.MemoryBackend;
import java.net.*;
import java.time.*;
import java.util.*;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.data.mongodb.core.MongoTemplate;
import static org.assertj.core.api.Assertions.*;

class KairoDeliveryTest {
    @Test
    void requiresConfiguredUrlAndPrefersEnvironment() {
        var file = new Properties();
        assertThatThrownBy(() -> KairoClient.baseUrl(Map.of(), file)).hasMessageContaining("KAIRO_API_UR");
        file.setProperty("KAIRO_API_URL", "https://file.example");
        assertThat(KairoClient.baseUrl(Map.of(), file)).isEqualTo("https://file.example");
        assertThat(KairoClient.baseUrl(Map.of("KAIRO_API_URL", "https://alias.example"), file))
                .isEqualTo("https://alias.example");
        assertThat(KairoClient.baseUrl(Map.of("KAIRO_API_UR", "https://env.example",
                "KAIRO_API_URL", "https://alias.example"), file)).isEqualTo("https://env.example");
    }

    @Test
    @ExtendWith(OutputCaptureExtension.class)
    void retriesSamePayloadAndResumesAcceptedScansWithoutReposting(CapturedOutput output) throws Exception {
        var db = new MongoServer(new MemoryBackend());
        var addr = db.bind();
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        var posts = new CopyOnWriteArrayList<String>();
        var reads = new AtomicInteger();
        var json = new ObjectMapper();
        server.createContext("/api/v1/scans/", exchange -> {
            String path = exchange.getRequestURI().getPath();
            int code;
            String result = "{\"secret\":\"private-value\"}";
            if (!"Bearer fake-key-345".equals(exchange.getRequestHeaders().getFirst("Authorization"))) {
                code = 401;
            } else if (path.endsWith("/completed") && exchange.getRequestMethod().equals("POST")) {
                posts.add(new String(exchange.getRequestBody().readAllBytes()));
                code = posts.size() == 1 ? 503 : 202;
            } else {
                code = reads.incrementAndGet() == 1 ? 401 : 200;
                if (code == 401) result = "error: Bearer fake-key-345";
                else result = json.writeValueAsString(Map.of("scanId", path.substring(path.lastIndexOf('/') + 1),
                        "status", "COMPLETED", "sent", 0, "failed", 0, "missingOfferIds", List.of()));
            }
            var bytes = result.getBytes();
            exchange.sendResponseHeaders(code, bytes.length);
            try (var out = exchange.getResponseBody()) { out.write(bytes); }
        });
        server.start();
        try (var conn = MongoClients.create("mongodb://127.0.0.1:" + addr.getPort())) {
            var mongo = new MongoTemplate(conn, "test");
            var client = new KairoClient(URI.create("http://127.0.0.1:" + server.getAddress().getPort()),
                    "fake-key-345", Duration.ofSeconds(5));
            var delivery = new KairoDelivery(mongo, client);
            var now = Instant.parse("2026-12-30T12:00:00Z");
            assertThatThrownBy(() -> delivery.complete("INTESA", List.of("intesa-1"), now)).hasMessageContaining("401");
            assertThat(posts).hasSize(2);
            assertThat(posts.get(0)).isEqualTo(posts.get(1));
            var payload = json.readTree(posts.get(0));
            assertThat(payload.path("newOffers").asInt()).isOne();
            assertThat(payload.at("/newOfferIds/0").asText()).isEqualTo("intesa-1");
            assertThat(payload.path("source").asText()).isEqualTo("INTESA");
            assertThat(payload.path("completedAt").asText()).isEqualTo(now.toString());
            assertThat(mongo.getCollection("kairo_pending").countDocuments()).isOne();
            new KairoDelivery(mongo, client).recover();
            assertThat(posts).hasSize(2);
            assertThat(reads.get()).isEqualTo(2);
            assertThat(mongo.getCollection("kairo_pending").countDocuments()).isZero();
            assertThat(delivery.complete("UNICREDIT", List.of(), now).status()).isEqualTo("COMPLETED");
            assertThat(json.readTree(posts.get(2)).path("source").asText()).isEqualTo("UNICREDIT");
            assertThat(json.readTree(posts.get(2)).path("newOfferIds")).isEmpty();
            assertThat(output.getAll()).contains("[INTESA] [KAIRO] → POST /api/v1/scans/completed", "[UNICREDIT] [KAIRO] ← GET", "tentativo 2/3",
                    "HTTP 503", "HTTP 202", "HTTP 401", "HTTP 200", " ms | body:",
                    "GET /api/v1/scans/", "body: (nessuno)", posts.get(0),
                    "\"status\":\"COMPLETED\"", "\"newOfferIds\":[]")
                    .doesNotContain("private-value", "fake-key-345", "Authorization:");
        } finally {
            server.stop(0);
            db.shutdownNow();
        }
    }
}
