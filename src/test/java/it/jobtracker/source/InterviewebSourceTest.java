package it.jobtracker.source;

import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.*;
import java.time.LocalDate;
import java.util.concurrent.CopyOnWriteArrayList;
import org.junit.jupiter.api.*;
import static java.nio.charset.StandardCharsets.UTF_8;
import static org.assertj.core.api.Assertions.*;

class InterviewebSourceTest {
    private final LocalDate today = LocalDate.of(2027, 1, 1);
    private final CopyOnWriteArrayList<String> requests = new CopyOnWriteArrayList<>();
    private HttpServer server;

    private String card(int id, String place) {
        return """
            <div class="vacancy__render"><div class="vacancy__title">
            <a href="/jobs/java-%d/it/"><h3>Java Developer</h3></a></div>
            <span title="Sede"><span>Sede</span>%s</span></div>
            """.formatted(id, place);
    }

    private FinecoSource source(String listing) throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            String path = exchange.getRequestURI().getPath();
            requests.add(path);
            String date = path.contains("-2/") ? "2026-12-30" : "2027-01-01";
            String detail = "<meta property='og:title' content='Java Developer'>" +
                    (path.contains("-1/") ? "" : """
                    <script type="application/ld+json">{"@type":"JobPosting","datePosted":"%s"}</script>
                    """.formatted(date)) + "<p>RAL: 45000</p>";
            byte[] data = (path.equals("/it/career") ? listing : detail).getBytes(UTF_8);
            exchange.getResponseHeaders().set("Content-Type","text/html; charset=UTF-8");
            exchange.sendResponseHeaders(200, data.length);
            exchange.getResponseBody().write(data);
            exchange.close();
        });
        server.start();
        return new FinecoSource(URI.create("http://127.0.0.1:" + server.getAddress().getPort()), 0);
    }

    @AfterEach void close() { server.stop(0); }

    @Test void readsUniqueItalianOffersWithOptionalDate() throws Exception {
        var source = source("<div id='tab-annunci'>" + card(1, "Milano Italia").repeat(2)
                + card(2, "Roma Italia") + card(3, "Milano Italia") + card(4, "London UK") + "</div>");
        var stats = new ScanStats();
        var jobs = source.fetchJobs(today, stats);
        assertThat(jobs).hasSize(2);
        var first = jobs.getFirst();
        assertThat(first.company()).isEqualTo("FINECO");
        assertThat(first.id()).isEqualTo("fineco-1");
        assertThat(first.publishedOn()).isNull();
        assertThat(first.city()).isEqualTo("Milano, IT");
        assertThat(first.url()).endsWith("/jobs/java-1/it/");
        assertThat(first.ral()).isEqualTo("45000");
        assertThat(jobs.getLast().publishedOn()).isEqualTo(today);
        assertThat(requests).hasSize(4).doesNotContain("/jobs/java-4/it/");
        assertThat(stats.rejected()).isEqualTo(2);
    }

    @Test void bancoBpmUsesItsOwnIdsAndFiltersOldPostings() throws Exception {
        var fineco = source("<div id='tab-annunci'>" + card(2, "Milano Italia")
                + card(3, "Milano Italia") + "</div>");
        var bpm = new BancoBpmSource(URI.create("http://127.0.0.1:" + server.getAddress().getPort()), 0);
        var stats = new ScanStats();
        var jobs = bpm.fetchJobs(today, stats);
        assertThat(jobs).singleElement().satisfies(job -> {
            assertThat(job.company()).isEqualTo("BANCO_BPM");
            assertThat(job.id()).isEqualTo("bancobpm-3");
            assertThat(job.city()).isEqualTo("Milano, IT");
            assertThat(job.url()).endsWith("/jobs/java-3/it/");
            assertThat(job.publishedOn()).isEqualTo(today);
        });
        assertThat(stats.rejected()).isOne();
        assertThat(fineco.fetchJobs(today).getFirst().id()).isEqualTo("fineco-3");
    }

    @Test void rejectsUnexpectedHtml() throws Exception {
        var source = source("<html>Errore</html>");
        assertThatThrownBy(() -> source.fetchJobs(today)).isInstanceOf(IOException.class);
    }

    @Test void acceptsExplicitEmptyList() throws Exception {
        var source = source("<div id='tab-annunci'>Nessuna posizione aperta</div>");
        assertThat(source.fetchJobs(today)).isEmpty();
    }
}
