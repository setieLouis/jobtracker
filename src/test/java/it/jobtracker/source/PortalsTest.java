package it.jobtracker.source;

import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.*;
import static java.nio.charset.StandardCharsets.UTF_8;
import static org.assertj.core.api.Assertions.*;

class PortalsTest {
    private static final LocalDate TODAY = LocalDate.of(2027, 1, 1);
    private final Map<String,String> pages = new HashMap<>();
    private HttpServer server;
    private String base;

    @BeforeEach void start() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            String key = exchange.getRequestURI().toString();
            String body = pages.getOrDefault(key, pages.get(exchange.getRequestURI().getPath()));
            if (body == null) exchange.sendResponseHeaders(404, -1);
            else {
                byte[] bytes = body.getBytes(UTF_8);
                exchange.sendResponseHeaders(200, bytes.length);
                exchange.getResponseBody().write(bytes);
            }
            exchange.close();
        });
        server.start();
        base = "http://127.0.0.1:" + server.getAddress().getPort();
    }

    @AfterEach void stop() { server.stop(0); }

    @Test void bnl() throws Exception {
        String filter = "<input id=checkbox-bnl checked>";
        pages.put("/", filter + """
                <div class=crd__content><i class=crd__location>IT-RM-Roma</i>
                <a href=/it/jobs/one>Analista</a></div><a class=page-number rel=next href=/two>2</a>
                """);
        pages.put("/it/jobs/one", "<body class=postid-1><time class=single__time>January 1, 2027</time>");
        pages.put("/two", filter + "Nessuna offerta");
        var source = new BnlSource(base + "/", 0);
        assertThat(source.fetchJobs(TODAY)).singleElement().satisfies(j -> assertThat(j.city()).isEqualTo("Roma, IT"));
        pages.put("/two", "Nessuna offerta");
        assertThatThrownBy(() -> source.fetchJobs(TODAY)).isInstanceOf(IOException.class);
    }

    @Test void ifis() throws Exception {
        String card = """
                <div class=list_card><h4><a href="/detail?JobID=7">Analista</a></h4>
                <span class=pub-date>01/01/2027</span></div>
                """;
        pages.put("/", card + "<div class=pager><a aria-label=2 href=/PagerAnnunci>2</a></div>");
        pages.put("/PagerAnnunci", card + card.replace("=7", "=8").replace("01/01/2027","31/12/2026"));
        pages.put("/detail", "Analista");
        assertThat(new IfisSource(base, 0).fetchJobs(TODAY)).extracting(j -> j.id()).containsExactly("banca_ifis-7");
    }

    @Test void credem() throws Exception {
        pages.put("/hcmRestApi/resources/latest/recruitingCEJobRequisitions", """
                {"items":[{"TotalJobsCount":1,"requisitionList":[
                 {"Id":"19","Title":"Analista","PostedDate":"2027-01-01","PrimaryLocationCountry":"IT",
                  "ShortDescriptionStr":"Analista"}]}]}
                """);
        var source = new OracleSource("CREDEM", URI.create(base), "CX_1", "CX_1", 0);
        assertThat(source.fetchJobs(TODAY)).singleElement().satisfies(j -> {
            assertThat(j.company()).isEqualTo("CREDEM");
            assertThat(j.id()).isEqualTo("credem-19");
        });
    }

    @Test void mediolanum() throws Exception {
        pages.put("/search", """
                <a data-tag=linkResult href="JobDetails.aspx?site=5&id=8">Analista</a>
                <a data-tag=linkResult>Candidatura spontanea</a>
                """);
        pages.put("/JobDetails.aspx", "<i data-tag=btnAddToSavedJobs></i>Sede di lavoro: Basiglio (MI)");
        assertThat(new MediolanumSource(base + "/search", 0).fetchJobs(TODAY)).singleElement().satisfies(j -> {
            assertThat(j.city()).isEqualTo("Basiglio, IT");
            assertThat(j.publishedOn()).isNull();
        });
    }

    @Test void mediobanca() throws Exception {
        var source = new InterviewebFeedSource("MEDIOBANCA", base, "mediobanca.intervieweb.it", 0) {
            @Override String feedUrl(String html) { return base + "/feed"; }
        };
        pages.put("/", "careers");
        pages.put("/feed", """
                [{"id":8,"nation":"Italia","title":"Analista","published":"01-01-2027 10:00",
                  "url":"https://mediobanca.intervieweb.it/job/8"},{"nation":"Francia"}]
                """);
        assertThat(source.fetchJobs(TODAY)).extracting(j -> j.id()).containsExactly("mediobanca-8");
    }

    @Test void piemonte() throws Exception {
        var source = new PiemonteSource(base, 0);
        assertThat(source.feedUrl("""
                <script src="https://zinrec.intervieweb.it/integration/announces_js.php?k=abc&amp;LAC=bancadelpiemontespa"></script>
                """)).contains("&k=abc&format=json_en");
        assertThatThrownBy(() -> source.feedUrl("")).isInstanceOf(IOException.class);
    }

    @Test void aidexa() throws Exception {
        pages.put("/", "<a href=/job_posting/risk-12>Risk</a>");
        pages.put("/job_posting/risk-12", "<h1>Risk</h1>(Milano, MI, Italia)");
        var source = new AidexaSource(base, 0);
        assertThat(source.fetchJobs(TODAY)).singleElement().satisfies(j -> assertThat(j.city()).isEqualTo("Milano, IT"));
        pages.put("/", "<a href=https://example.com/job_posting/risk-12>Risk</a>");
        assertThatThrownBy(() -> source.fetchJobs(TODAY)).isInstanceOf(IOException.class);
    }

    @Test void cherry() throws Exception {
        pages.put("/", """
                <article class=cb-job-card><h2 class=cb-job-title>Risk</h2><button data-target=job></button></article>
                <div id=job><h2 class=cb-modal-title>Risk</h2><iframe class=cb-job-iframe src="/?IdForm=98"></iframe></div>
                """);
        assertThat(new CherrySource(base, 0).fetchJobs(TODAY)).extracting(j -> j.id()).containsExactly("cherry_bank-98");
    }

    @Test void profilo() throws Exception {
        pages.put("/", """
                <div id=accordion-1>
                <div class=accordion-item id=first><div class=accordion-title>Candidatura spontanea</div></div>
                <div class=accordion-item id=second><div class=accordion-title>Analista</div></div></div>
                """);
        var source = new ProfiloSource(base, 0);
        var jobs = source.fetchJobs(TODAY);
        assertThat(jobs).singleElement().satisfies(j -> assertThat(j.url()).endsWith("#second"));
        assertThat(source.fetchJobs(TODAY.plusDays(1))).isEqualTo(jobs);
    }

    @Test void iccrea() throws Exception {
        pages.put("/hcmRestApi/resources/latest/recruitingCEJobRequisitions", """
                {"items":[{"TotalJobsCount":1,"requisitionList":[
                 {"Id":"19","Title":"Analista","PostedDate":"2027-01-01","PrimaryLocationCountry":"IT",
                  "ShortDescriptionStr":"BCC Romagna - sede di Milano"}]}]}
                """);
        var source = new OracleSource("ICCREA", URI.create(base), "CX_1", "CX_1", 0);
        assertThat(source.fetchJobs(TODAY)).singleElement().satisfies(j -> {
            assertThat(j.company()).isEqualTo("ICCREA");
            assertThat(j.id()).isEqualTo("iccrea-19");
        });
    }

    private void checkSap(String code) throws Exception {
        pages.put("/?it&startrow=0", """
                <a class=jobTitle-link href=/job/risk/1/>Analista</a>
                <a href="?it&startrow=10">2</a>
                """);
        pages.put("/?it&startrow=10", "<a class=jobTitle-link href=/job/risk/2/>Candidatura spontanea</a>");
        pages.put("/job/risk/1/", """
                <meta itemprop=datePosted content="Fri Jan 1 08:00:00 CET 2027">
                <div id=job-location><span class=jobGeoLocation>Bolzano, IT, 39100</span></div>
                """);
        assertThat(new SapSource(code, base + "/?it", 0).fetchJobs(TODAY)).singleElement()
                .satisfies(j -> assertThat(j.company()).isEqualTo(code));
    }

    @Test void cassaCentrale() throws Exception {
        checkSap("CASSA_CENTRALE");
    }

    @Test void roma() throws Exception {
        pages.put("/hcmRestApi/resources/latest/recruitingCEJobRequisitions", """
                {"items":[{"TotalJobsCount":1,"requisitionList":[
                 {"Id":"19","Title":"Analista","PostedDate":"2027-01-01","PrimaryLocationCountry":"IT",
                  "ShortDescriptionStr":"Banca di Credito Cooperativo di Roma"}]}]}
                """);
        var source = new OracleSource("ICCREA", URI.create(base), "CX_1", "CX_1", 0);
        assertThat(source.fetchJobs(TODAY)).singleElement().satisfies(j -> {
            assertThat(j.company()).isEqualTo("BCC Roma");
            assertThat(j.id()).isEqualTo("iccrea-19");
        });
    }

    @Test void milano() throws Exception {
        pages.put("/hcmRestApi/resources/latest/recruitingCEJobRequisitions", """
                {"items":[{"TotalJobsCount":1,"requisitionList":[
                 {"Id":"19","Title":"Analista","PostedDate":"2027-01-01","PrimaryLocationCountry":"IT",
                  "ShortDescriptionStr":"BCC Milano"}]}]}
                """);
        var source = new OracleSource("ICCREA", URI.create(base), "CX_1", "CX_1", 0);
        assertThat(source.fetchJobs(TODAY)).singleElement().satisfies(j -> {
            assertThat(j.company()).isEqualTo("BCC Milano");
            assertThat(j.id()).isEqualTo("iccrea-19");
        });
    }

    @Test void sparkasse() throws Exception {
        checkSap("SPARKASSE");
    }

    @Test void deutscheBank() throws Exception {
        pages.put("/", """
                {"SearchResult":{"SearchResultCountAll":1,"SearchResultItems":[{"MatchedObjectDescriptor":{
                "PositionID":"123","PositionTitle":"Analyst","PublicationStartDate":"2027-01-01",
                "PositionLocation":[{"CountryCode":"IT","CityName":"Roma"},{"CountryCode":"DE","CityName":"Berlin"}],
                "ApplyURI":["https://db.wd3.myworkdayjobs.com/job/123/apply"]}}]}}
                """);
        var source = new DeutscheBankSource(base + "/", 0);
        assertThat(source.fetchJobs(TODAY)).singleElement().satisfies(job -> {
            assertThat(job.id()).isEqualTo("deutsche_bank-123");
            assertThat(job.city()).isEqualTo("Roma, IT");
        });
        assertThat(source.fetchJobs(TODAY.plusDays(1))).isEmpty();
    }

    @Test void internationalPages() throws Exception {
        String page = """
                <section id=search-results data-current-page=%d data-total-pages=2 data-total-job-results=2>
                <a href=/job/1 data-job-id=1>Risk</a>%s</section>
                """;
        pages.put("/", page.formatted(1, "<a class=next href=/second>2</a>"));
        pages.put("/second", page.formatted(2, "<a href=/job/2 data-job-id=2>Finance</a>"));
        String detail = """
                <script type="application/ld+json">
                {"@type":"JobPosting","title":"Risk","datePosted":"2027-01-01",
                 "jobLocation":[{"address":{"addressCountry":"IT","addressLocality":"Milano"}}]}
                </script>
                """;
        pages.put("/job/1", detail);
        pages.put("/job/2", detail.replace("2027-01-01", "2026-12-31"));
        var source = new TalentBrewSource("ING", base, 0);
        assertThat(source.fetchJobs(TODAY)).extracting(j -> j.id()).containsExactly("ing-1");
        pages.put("/job/1", detail.replace("IT", "FR"));
        assertThatThrownBy(() -> source.fetchJobs(TODAY)).isInstanceOf(IOException.class);
    }
}
