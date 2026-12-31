package it.jobtracker.source;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import it.jobtracker.model.JobOffer;
import java.io.IOException;
import java.net.URI;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.*;
import java.util.regex.Pattern;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

@Component
@Profile("unicredit")
class UniCreditSource implements JobSource {
    private static final org.slf4j.Logger log = LoggerFactory.getLogger(UniCreditSource.class);
    private static final String ROOT = "/it_IT/jobsuche";
    private static final Pattern DETAIL = Pattern.compile(ROOT + "/JobDetail/[^/]+/([0-9]+)/?");
    private static final Pattern OFFSET = Pattern.compile("[?&]jobOffset=([0-9]+)");
    private static final ObjectMapper JSON = new ObjectMapper();
    private final URI base;
    private final long delay;

    UniCreditSource(@Value("${unicredit.base-url:https://careers.unicredit.eu}") URI base,
                    @Value("${unicredit.delay-ms:1000}") long delay) {
        this.base = base;
        this.delay = delay;
    }

    @Override public String name() { return "UNICREDIT"; }

    private Document read(String path) throws IOException {
        try {
            Thread.sleep(delay);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("Scansione UniCredit interrotta", e);
        }
        var response = Jsoup.connect(base.resolve(path).toString()).userAgent("JobTracker/0.1")
                .header("Accept-Language", "it-IT,it").followRedirects(false).timeout(20000).execute();
        if (response.statusCode() != 200) throw new IOException("UniCredit HTTP " + response.statusCode());
        return response.parse();
    }

    @Override public List<JobOffer> fetchJobs(LocalDate today) throws IOException {
        return fetchJobs(today, new ScanStats());
    }

    record Listing(String id, String path, String title) {}

    static List<Listing> italianJobs(Document page) throws IOException {
        var links = page.select("h3.article__header__text__title a[href*=/JobDetail/]");
        if (links.isEmpty()) throw new IOException("Elenco UniCredit non riconosciuto");
        var jobs = new ArrayList<Listing>();
        for (var link : links) {
            var header = link.closest(".article__header__text");
            if (header == null) header = link.parent().parent();
            var location = header.selectFirst(".job-info-icon_world");
            if (location == null) throw new IOException("Nazione UniCredit non disponibile");
            if (!location.text().matches("(?i)^(Italia|Italy)(\\s*,.*)?$")) continue;
            var path = URI.create(link.absUrl("href")).getRawPath();
            var matcher = DETAIL.matcher(path);
            if (!matcher.matches()) throw new IOException("URL scheda UniCredit non riconosciuto");
            jobs.add(new Listing(matcher.group(1), path, link.text()));
        }
        return jobs;
    }

    private static String field(Document page, String label) {
        for (var row : page.select(".article__content__view__field")) {
            var key = row.selectFirst(".article__content__view__field__label");
            var value = row.selectFirst(".article__content__view__field__value");
            if (key != null && value != null && key.text().equalsIgnoreCase(label)) return value.text();
        }
        return "";
    }

    static LocalDate publishedOn(Document page) throws IOException {
        for (var script : page.select("script[type=application/ld+json]")) {
            JsonNode root;
            try { root = JSON.readTree(script.data()); }
            catch (IOException ignored) { continue; }
            if (root == null) continue;
            for (var node : root.findParents("datePosted")) {
                if (!"JobPosting".equals(node.path("@type").asText())) continue;
                try { return LocalDate.parse(node.path("datePosted").asText().split("T", 2)[0]); }
                catch (DateTimeParseException ignored) { }
            }
        }
        throw new IOException("Data di pubblicazione assente o non valida");
    }

    static JobOffer offer(Listing job, Document detail, LocalDate date) {
        var city = field(detail, "Città");
        var pay = field(detail, "Retribuzione");
        return new JobOffer("unicredit-" + job.id(), job.title(), city.isBlank() ? "" : city + ", IT",
                date, detail.location(), pay.isBlank() ? AnnualSalary.ral(detail) : pay, "UNICREDIT");
    }

    @Override public List<JobOffer> fetchJobs(LocalDate today, ScanStats stats) throws IOException {
        var result = new ArrayList<JobOffer>();
        var seen = new HashSet<String>();
        int offset = 0;
        while (true) {
            var page = read(offset == 0 ? ROOT : ROOT + "/SearchJobs/?jobRecordsPerPage=15&jobOffset=" + offset);
            var jobs = italianJobs(page);
            stats.pageRead();
            log.info("UniCredit | Pagina {} | Annunci italiani {}", stats.pages(), jobs.size());
            for (var job : jobs) {
                if (!seen.add(job.id())) continue;
                var detail = read(job.path());
                LocalDate date;
                try { date = publishedOn(detail); }
                catch (IOException e) {
                    stats.missingDate();
                    log.warn("UniCredit | ID {} | {}", job.id(), e.getMessage());
                    continue;
                }
                boolean accepted = today.equals(date);
                stats.classified(accepted);
                log.info("UniCredit | ID {} | {} | {}", job.id(), date, accepted ? "ACCETTATA" : "SCARTATA");
                if (accepted) result.add(offer(job, detail, date));
            }
            var next = page.selectFirst("a.paginationNextLink[href]");
            if (next == null) return result;
            var cursor = OFFSET.matcher(next.attr("href"));
            if (!cursor.find() || Integer.parseInt(cursor.group(1)) <= offset)
                throw new IOException("Paginazione UniCredit non valida");
            offset = Integer.parseInt(cursor.group(1));
        }
    }
}
