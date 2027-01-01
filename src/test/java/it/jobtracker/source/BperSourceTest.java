package it.jobtracker.source;

import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.time.LocalDate;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Function;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.assertj.core.api.Assertions.*;

class BperSourceTest {
    private static final LocalDate TODAY = LocalDate.parse("2027-01-01");
    private final CopyOnWriteArrayList<String> queries = new CopyOnWriteArrayList<>();
    private HttpServer server;

    private BperSource source(Function<String, String> response) throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/hcmRestApi/resources/latest/recruitingCEJobRequisitions", exchange -> {
            String query = exchange.getRequestURI().getQuery();
            queries.add(query);
            var bytes = response.apply(query).getBytes(UTF_8);
            exchange.sendResponseHeaders(200, bytes.length);
            exchange.getResponseBody().write(bytes);
            exchange.close();
        });
        server.start();
        return new BperSource(URI.create("http://127.0.0.1:" + server.getAddress().getPort()), 0);
    }

    @AfterEach void stop() { server.stop(0); }

    private String page(int total, String rows) {
        return """
                {"items":[{"TotalJobsCount":%d,"requisitionList":[%s]}]}
                """.formatted(total, rows);
    }

    @Test void importsItalianOffersForTodayAcrossPages() throws Exception {
        String job = """
                {"Id":"37","Title":"Analista","PostedDate":"2027-01-01","PrimaryLocationCountry":"IT",
                 "PrimaryLocation":"Milano","secondaryLocations":[{"Name":"Torino"}],
                 "ShortDescriptionStr":"<p>RAL: 45000</p>"}
                """;
        var source = source(q -> q.contains("offset=0,") ? page(5, """
                {"Id":"1","PostedDate":"2026-12-31","PrimaryLocationCountry":"IT"},
                {"Id":"2","PostedDate":"2027-01-01","PrimaryLocationCountry":"FR"},
                {"Id":"3","PostedDate":null}
                """) : page(5, job + "," + job));
        var stats = new ScanStats();
        assertThat(source.fetchJobs(TODAY, stats)).singleElement().satisfies(offer -> {
            assertThat(offer.id()).isEqualTo("bper-37");
            assertThat(offer.company()).isEqualTo("BPER");
            assertThat(offer.title()).isEqualTo("Analista");
            assertThat(offer.city()).isEqualTo("Milano - Torino");
            assertThat(offer.publishedOn()).isEqualTo(TODAY);
            assertThat(offer.url()).endsWith("/it/sites/BPER-Lavora-Con-Noi/job/37");
            assertThat(offer.ral()).isEqualTo("45000");
        });
        assertThat(queries).hasSize(2).allMatch(q -> q.contains("siteNumber=CX_1001"));
        assertThat(queries.get(1)).contains("offset=3,");
        assertThat(stats.accepted()).isOne();
        assertThat(stats.pages()).isEqualTo(2);
        assertThat(stats.rejected()).isEqualTo(2);
        assertThat(stats.warnings()).isOne();
    }

    @Test void emptyPortalIsValid() throws Exception {
        assertThat(source(q -> page(0, "")).fetchJobs(TODAY)).isEmpty();
    }

    @Test void incompletePageFailsBatch() throws Exception {
        var source = source(q -> page(2, ""));
        assertThatThrownBy(() -> source.fetchJobs(TODAY)).isInstanceOf(IOException.class);
    }

    @Test void unknownFormatFailsBatch() throws Exception {
        var source = source(q -> "{}");
        assertThatThrownBy(() -> source.fetchJobs(TODAY)).isInstanceOf(IOException.class);
    }
}
