package it.jobtracker.source;

import it.jobtracker.model.JobOffer;

import com.sun.net.httpserver.HttpServer;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.ArrayList;
import org.jsoup.Jsoup;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import static org.assertj.core.api.Assertions.*;

class IntesaSanpaoloSourceTest {
    @Test
    void readsAnnualSalaryWithoutLosingQualifiers() {
        assertThat(IntesaSanpaoloSource.ral(Jsoup.parse(
                "<li>Retribuzione annua lorda a partire da <b>60.000&nbsp;€</b></li>")))
                .isEqualTo("a partire da 60.000 €");
        assertThat(IntesaSanpaoloSource.ral(Jsoup.parse("RAL: 35.000 – 45.000 euro più bonus")))
                .isEqualTo("35.000 – 45.000 euro");
        assertThat(IntesaSanpaoloSource.ral(Jsoup.parse("RAL commisurata all’esperienza. Bonus 5000 €"))).isNull();
        assertThat(IntesaSanpaoloSource.ral(Jsoup.parse("Stipendio mensile 2.000 €"))).isNull();
    }

    @Test
    void readsEnglishDates() throws Exception {
        assertThat(IntesaSanpaoloSource.publishedOn(Jsoup.parse(
                "<span>Date:&nbsp;</span> <span>Nov 29, 2026</span>")))
                .isEqualTo(LocalDate.of(2026, 11, 29));
        assertThat(IntesaSanpaoloSource.publishedOn(Jsoup.parse("Date: Dec 2, 2026")))
                .isEqualTo(LocalDate.of(2026, 12, 2));
    }

    @Test
    void readsDates() throws Exception {
        assertThat(IntesaSanpaoloSource.publishedOn(Jsoup.parse("Data:&nbsp; 28 nov 2026")))
                .isEqualTo("2026-11-28");
        assertThat(IntesaSanpaoloSource.publishedOn(Jsoup.parse(
                "<script type='application/ld+json'>{\"datePosted\":\"2026-09-10\"}</script>")))
                .isEqualTo("2026-09-10");
        assertThatThrownBy(() -> IntesaSanpaoloSource.publishedOn(Jsoup.parse("Errore")))
                .isInstanceOf(java.io.IOException.class);
    }

    @Test
    @ExtendWith(OutputCaptureExtension.class)
    void continuesAfterMissingDateAndStopsAtFirstOlderJob(CapturedOutput output) throws Exception {
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        var requests = new ArrayList<String>();
        var searches = new ArrayList<String>();
        server.createContext("/", exchange -> {
            var uri = exchange.getRequestURI();
            requests.add(uri.getPath());
            if (uri.getPath().equals("/search/")) searches.add(uri.getQuery());
            var html = switch (uri.getPath()) {
                case "/search/" -> uri.getQuery().endsWith("startrow=0") ? """
                        <table><tr><td><a href="/job/Test/11/">Java</a>
                        <a href="/job/Test/11/">Java</a></td><td class="colLocation">Milano</td></tr></table>
                        <a href="/job/Test/13/">Risk</a>
                        <a href="/search/?startrow=25">2</a>
                        """ : "<a href='/job/Test/12/'>Analyst</a><a href='/job/Test/14/'>Sales</a><a href='?startrow=50'>3</a>";
                case "/job/Test/11/" -> "Data: 2 dic 2026";
                case "/job/Test/13/" -> "Data assente";
                default -> "Data: 1 dic 2026";
            };
            var bytes = html.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "text/html;charset=UTF-8");
            exchange.sendResponseHeaders(200, bytes.length);
            try (var out = exchange.getResponseBody()) { out.write(bytes); }
        });
        server.start();
        try {
            var source = new IntesaSanpaoloSource(URI.create("http://127.0.0.1:" + server.getAddress().getPort()), 0);
            var today = LocalDate.of(2026, 12, 2);
            var stats = new ScanStats();
            assertThat(source.fetchJobs(today, stats)).containsExactly(new JobOffer(
                    "intesa-11", "Java", "Milano", today,
                    "http://127.0.0.1:" + server.getAddress().getPort() + "/job/Test/11/"));
            assertThat(stats.pages()).isEqualTo(2);
            assertThat(stats.analyzed()).isEqualTo(3);
            assertThat(stats.accepted()).isOne();
            assertThat(stats.rejected()).isOne();
            assertThat(stats.warnings()).isOne();
            assertThat(searches).hasSize(2).allSatisfy(query ->
                    assertThat(query.split("&")).contains("optionsFacetsDD_country=IT", "sortColumn=referencedate", "sortDirection=desc"));
            assertThat(requests).containsExactly("/search/", "/job/Test/11/", "/job/Test/13/", "/search/", "/job/Test/12/");
            assertThat(output.getAll()).containsSubsequence(
                    "Pagina 1 | Annunci trovati: 2",
                    "ID 11 | Milano | 2026-12-02 | ACCETTATA",
                    "ID 13 | Data assente",
                    "Pagina 2 | Annunci trovati: 2",
                    "ID 12 | - | 2026-12-01 | SCARTATA",
                    "Scansione terminata alla prima offerta precedente a oggi (2026-12-01)");
        } finally {
            server.stop(0);
        }
    }
}
