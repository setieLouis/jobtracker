package it.jobtracker.source;

import it.jobtracker.model.JobOffer;

import java.io.IOException;
import java.net.URI;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeFormatterBuilder;
import java.time.format.DateTimeParseException;
import java.util.*;
import java.util.regex.Pattern;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

@Component
@Profile("intesa")
class IntesaSanpaoloSource implements JobSource {
    private static final Logger log = LoggerFactory.getLogger(IntesaSanpaoloSource.class);
    private static final Pattern ID = Pattern.compile("/job/.+?/(\\d+)/?$");
    private static final Pattern OFFSET = Pattern.compile("[?&]startrow=(\\d+)");
    private static final Pattern DAY_FIRST = Pattern.compile(
            "(?iu)\\b(?:data|date)\\s*:\\s*(\\d{1,2}\\s+\\p{L}{3,4})\\.?\\s+(\\d{4})");
    private static final Pattern MONTH_FIRST = Pattern.compile(
            "(?iu)\\bdate\\s*:\\s*([a-z]{3})\\.?\\s+(\\d{1,2}),\\s*(\\d{4})");
    private static final DateTimeFormatter ENGLISH = new DateTimeFormatterBuilder()
            .parseCaseInsensitive().appendPattern("MMM d uuuu").toFormatter(Locale.ENGLISH);
    private static final DateTimeFormatter ITALIAN = new DateTimeFormatterBuilder()
            .parseCaseInsensitive().appendPattern("d MMM uuuu").toFormatter(Locale.ITALIAN);
    private final URI base;
    private final long delay;

    IntesaSanpaoloSource(@Value("${intesa.base-url:https://jobs.intesasanpaolo.com}") URI base,
                         @Value("${intesa.delay-ms:1000}") long delay) {
        this.base = base;
        this.delay = delay;
    }

    private Document read(String path) throws IOException {
        try {
            Thread.sleep(delay);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("Importazione interrotta", e);
        }
        var response = Jsoup.connect(base.resolve(path).toString())
                .userAgent("JobTracker/0.1").header("Accept-Language", "it-IT,it")
                .followRedirects(false).timeout(15000).execute();
        if (response.statusCode() != 200) throw new IOException("HTTP " + response.statusCode());
        return response.parse();
    }

    private static final String AMOUNT = "(?:€|EUR)?\\s*\\d{1,3}(?:[. ]\\d{3}|\\d{2,3})"
            + "(?:,\\d{2})?(?:\\s*(?:€|euro\\b|EUR\\b))?";
    private static final Pattern RAL = Pattern.compile(
            "(?iu)\\b(?:retribuzione\\s+annua(?:le)?\\s+lorda|RAL)\\b\\s*[:=–-]?\\s*"
            + "((?:(?:a partire da|fino a|compresa tra|tra|da|di|minima di|pari a|circa)\\s+)?"
            + AMOUNT + "(?:\\s*(?:[-–—]|a|e)\\s*" + AMOUNT + ")?)(?![\\d.,]\\d|\\w)");

    static String ral(Document page) {
        var match = RAL.matcher(page.text().replace('\u00a0', ' ').replace('\u202f', ' '));
        return match.find() ? match.group(1).strip() : null;
    }

    static LocalDate publishedOn(Document page) throws IOException {
        var text = page.text().replace('\u00a0', ' ');
        var matcher = DAY_FIRST.matcher(text);
        try {
            if (matcher.find()) return LocalDate.parse(matcher.group(1) + " " + matcher.group(2), ITALIAN);
            var english = MONTH_FIRST.matcher(text);
            if (english.find()) {
                return LocalDate.parse(english.group(1) + " " + english.group(2) + " " + english.group(3), ENGLISH);
            }
            var structured = Pattern.compile("\"datePosted\"\\s*:\\s*\"(\\d{4}-\\d{2}-\\d{2})")
                    .matcher(page.select("script[type=application/ld+json]").html());
            if (structured.find()) return LocalDate.parse(structured.group(1));
        } catch (DateTimeParseException e) {
            throw new IOException("Data non valida", e);
        }
        throw new IOException("Data assente nella scheda");
    }

    @Override
    public List<JobOffer> fetchJobs(LocalDate today) throws IOException {
        return fetchJobs(today, new ScanStats());
    }

    @Override
    public List<JobOffer> fetchJobs(LocalDate today, ScanStats stats) throws IOException {
        var offers = new ArrayList<JobOffer>();
        var seen = new HashSet<String>();
        record Listing(String path, Element link) {}
        int offset = 0;
        while (true) {
            var page = read("/search/?q=&optionsFacetsDD_country=IT&sortColumn=referencedate&sortDirection=desc&startrow=" + offset);
            int next = Integer.MAX_VALUE;
            var listings = new LinkedHashMap<String, Listing>();
            for (Element link : page.select("a[href]")) {
                var cursor = OFFSET.matcher(link.attr("href"));
                if (cursor.find()) {
                    int value = Integer.parseInt(cursor.group(1));
                    if (value > offset) next = Math.min(next, value);
                }
                String path = link.absUrl("href").replaceFirst("^https?://[^/]+", "");
                var id = ID.matcher(path.split("[?#]", 2)[0]);
                if (id.matches() && !link.text().isBlank()) {
                    listings.putIfAbsent(id.group(1), new Listing(id.group(), link));
                }
            }
            listings.keySet().removeAll(seen);
            stats.pageRead();
            log.info("Pagina {} | Annunci trovati: {}", stats.pages(), listings.size());
            if (listings.isEmpty()) throw new IOException("Elenco assente o ripetuto a startrow=" + offset);
            seen.addAll(listings.keySet());
            for (var entry : listings.entrySet()) {
                var id = entry.getKey();
                var link = entry.getValue().link();
                var detail = read(entry.getValue().path());
                try {
                    var date = publishedOn(detail);
                    var row = link.closest("tr");
                    var city = row == null ? null : row.selectFirst(".jobLocation, .colLocation, [itemprop=jobLocation]");
                    var location = city == null ? "" : city.text();
                    boolean accepted = date.equals(today);
                    stats.classified(accepted);
                    log.info("ID {} | {} | {} | {}", id, location.isBlank() ? "-" : location, date,
                            accepted ? "ACCETTATA" : "SCARTATA");
                    if (date.isBefore(today)) {
                        log.info("Scansione terminata alla prima offerta precedente a oggi ({})", date);
                        return offers;
                    }
                    if (accepted) offers.add(new JobOffer("intesa-" + id, link.text(), location, date, detail.location(), ral(detail)));
                } catch (IOException e) {
                    if (Thread.currentThread().isInterrupted()) throw e;
                    stats.missingDate();
                    log.warn("ID {} | {}", id, e.getMessage());
                }
            }
            if (next == Integer.MAX_VALUE) return offers;
            offset = next;
        }
    }
}
