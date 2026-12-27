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
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

@Component
@Profile("intesa")
class IntesaSanpaoloSource implements JobSource {
    private static final Pattern ID = Pattern.compile("/job/.+?/(\\d+)/?$");
    private static final Pattern OFFSET = Pattern.compile("[?&]startrow=(\\d+)");
    private static final Pattern DATE = Pattern.compile(
            "(?iu)\\b(?:data|date)\\s*:\\s*(\\d{1,2}\\s+\\p{L}{3,4})\\.?\\s+(\\d{4})");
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

    static LocalDate publishedOn(Document page) throws IOException {
        var matcher = DATE.matcher(page.text().replace('\u00a0', ' '));
        try {
            if (matcher.find()) return LocalDate.parse(matcher.group(1) + " " + matcher.group(2), ITALIAN);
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
        var offers = new ArrayList<JobOffer>();
        var seen = new HashSet<String>();
        int offset = 0;
        while (true) {
            var page = read("/search/?q=&sortColumn=referencedate&sortDirection=desc&startrow=" + offset);
            int next = Integer.MAX_VALUE;
            int before = seen.size();
            boolean allOlder = true;
            for (Element link : page.select("a[href]")) {
                var cursor = OFFSET.matcher(link.attr("href"));
                if (cursor.find()) {
                    int value = Integer.parseInt(cursor.group(1));
                    if (value > offset) next = Math.min(next, value);
                }
                String path = link.absUrl("href").replaceFirst("^https?://[^/]+", "");
                var id = ID.matcher(path.split("[?#]", 2)[0]);
                if (!id.matches() || link.text().isBlank() || !seen.add(id.group(1))) continue;
                var detail = read(id.group());
                try {
                    var date = publishedOn(detail);
                    if (date.isBefore(today)) continue;
                    allOlder = false;
                    if (!date.equals(today)) continue;
                    var row = link.closest("tr");
                    var city = row == null ? null : row.selectFirst(".jobLocation, .colLocation, [itemprop=jobLocation]");
                    offers.add(new JobOffer("intesa-" + id.group(1), link.text(),
                            city == null ? "" : city.text(), date));
                } catch (IOException e) {
                    if (Thread.currentThread().isInterrupted()) throw e;
                    allOlder = false;
                    LoggerFactory.getLogger(getClass()).warn("Scheda {} saltata: {}", id.group(1), e.getMessage());
                }
            }
            if (seen.size() == before) throw new IOException("Elenco assente o ripetuto a startrow=" + offset);
            if (allOlder || next == Integer.MAX_VALUE) return offers;
            offset = next;
        }
    }
}
