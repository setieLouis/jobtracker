package it.jobtracker.source;

import it.jobtracker.model.JobOffer;

import com.sun.net.httpserver.HttpServer;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.ArrayList;
import org.jsoup.Jsoup;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;

class IntesaSanpaoloSourceTest {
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
    void followsPagesAndSkipsDuplicateLinksAndOlderJobs() throws Exception {
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        var requests = new ArrayList<String>();
        server.createContext("/", exchange -> {
            var uri = exchange.getRequestURI();
            requests.add(uri.getPath());
            var html = switch (uri.getPath()) {
                case "/search/" -> uri.getQuery().endsWith("startrow=0") ? """
                        <table><tr><td><a href="/job/Test/11/">Java</a>
                        <a href="/job/Test/11/">Java</a></td><td class="colLocation">Milano</td></tr></table>
                        <a href="/search/?startrow=25">2</a>
                        """ : "<a href='/job/Test/12/'>Analyst</a><a href='?startrow=50'>3</a>";
                case "/job/Test/11/" -> "Data: 2 dic 2026";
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
            assertThat(source.fetchJobs(today)).containsExactly(new JobOffer("intesa-11", "Java", "Milano", today));
            assertThat(requests).containsExactly("/search/", "/job/Test/11/", "/search/", "/job/Test/12/");
        } finally {
            server.stop(0);
        }
    }
}
