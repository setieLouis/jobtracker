package it.jobtracker.source;

import com.sun.net.httpserver.HttpServer;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.concurrent.CopyOnWriteArrayList;
import org.jsoup.Jsoup;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;

class UniCreditSourceTest {
    private static String row(int id, String country) {
        return """
                <div class="article__header__text">
                <h3 class="article__header__text__title"><a href="/it_IT/jobsuche/JobDetail/Test/%d">Developer</a></h3>
                <span class="job-info-icon_world">%s</span></div>
                """.formatted(id, country);
    }

    @Test
    void filtersBeforeOpeningDetailsAndDoesNotAssumeDateOrder() throws Exception {
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        var requests = new CopyOnWriteArrayList<String>();
        server.createContext("/", exchange -> {
            String path = exchange.getRequestURI().toString();
            requests.add(path);
            String html = switch (path) {
                case "/it_IT/jobsuche" -> row(1, "Austria, Vienna")
                        + "<a class='paginationNextLink' href='?jobRecordsPerPage=15&amp;jobOffset=15'>Avanti</a>";
                case "/it_IT/jobsuche/SearchJobs/?jobRecordsPerPage=15&jobOffset=15" ->
                        row(2, "Italia") + row(3, "Italia") + row(4, "Italia, Bologna") + row(4, "Italia");
                case "/it_IT/jobsuche/JobDetail/Test/2" ->
                        "<script type='application/ld+json'>{\"@type\":\"JobPosting\",\"datePosted\":\"2026-12-08\"}</script>";
                case "/it_IT/jobsuche/JobDetail/Test/4" -> """
                        <script type="application/ld+json">{"@type":"JobPosting","datePosted":"2026-12-09"}</script>
                        <div class="article__content__view__field">
                         <div class="article__content__view__field__label">Città</div>
                         <div class="article__content__view__field__value">BOLOGNA</div></div>
                        <div class="article__content__view__field">
                         <div class="article__content__view__field__label">Retribuzione</div>
                         <div class="article__content__view__field__value">€ 60.000 - € 70.000</div></div>
                        """;
                default -> "Data di inizio 09.12.2026";
            };
            var bytes = html.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "text/html;charset=UTF-8");
            exchange.sendResponseHeaders(200, bytes.length);
            try (var out = exchange.getResponseBody()) { out.write(bytes); }
        });
        server.start();
        try {
            var base = URI.create("http://127.0.0.1:" + server.getAddress().getPort());
            var stats = new ScanStats();
            var jobs = new UniCreditSource(base, 0).fetchJobs(LocalDate.of(2026, 12, 9), stats);
            assertThat(requests).hasSize(5).doesNotContain("/it_IT/jobsuche/JobDetail/Test/1");
            assertThat(stats.pages()).isEqualTo(2);
            assertThat(stats.rejected()).isOne();
            assertThat(stats.warnings()).isOne();
            assertThat(jobs).singleElement().satisfies(job -> {
                assertThat(job.id()).isEqualTo("unicredit-4");
                assertThat(job.company()).isEqualTo("UNICREDIT");
                assertThat(job.city()).isEqualTo("BOLOGNA, IT");
                assertThat(job.url()).isEqualTo(base + "/it_IT/jobsuche/JobDetail/Test/4");
                assertThat(job.ral()).isEqualTo("€ 60.000 - € 70.000");
            });
        } finally { server.stop(0); }
    }

    @Test
    void rejectsUnrecognizedListing() {
        assertThatIOException().isThrownBy(() -> UniCreditSource.italianJobs(Jsoup.parse("Errore")));
    }
}
