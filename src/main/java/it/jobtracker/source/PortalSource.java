package it.jobtracker.source;

import it.jobtracker.model.JobOffer;
import java.io.IOException;
import java.net.URI;
import java.time.LocalDate;
import java.util.*;
import java.util.regex.Pattern;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;

/** Una scansione accumula gli annunci solo dopo aver verificato le pagine del portale. */
abstract class PortalSource implements JobSource {
    final String code;
    final URI start;
    private final boolean undated;
    private final long delay;

    PortalSource(String code, String url, boolean undated, long delay) {
        this.code = code;
        this.start = URI.create(url);
        this.undated = undated;
        this.delay = delay;
    }

    public String name() { return code; }
    public boolean acceptsUndated() { return undated; }

    public List<JobOffer> fetchJobs(LocalDate today) throws IOException {
        return fetchJobs(today, new ScanStats());
    }

    public List<JobOffer> fetchJobs(LocalDate today, ScanStats stats) throws IOException {
        var scan = new Scan(today, stats);
        try {
            collect(scan);
        } catch (IllegalArgumentException | java.time.DateTimeException e) {
            throw new IOException(code + ": dati del portale non validi", e);
        }
        return List.copyOf(scan.jobs.values());
    }

    abstract void collect(Scan scan) throws IOException;
    boolean allowedHost(URI uri) { return start.getAuthority().equalsIgnoreCase(uri.getAuthority()); }

    static String required(Element root, String selector) throws IOException {
        Element node = root.selectFirst(selector);
        if (node == null || node.text().isBlank()) throw new IOException("Campo assente: " + selector);
        return node.text();
    }

    static String field(String input, String expression) throws IOException {
        var match = Pattern.compile(expression).matcher(input);
        if (!match.find()) throw new IOException("Formato inatteso per " + expression);
        return match.group(1);
    }

    static String optional(Element root, String selector) {
        var node = root.selectFirst(selector);
        return node == null ? "" : node.text();
    }

    final class Scan {
        final LocalDate today;
        final ScanStats stats;
        final Map<String, JobOffer> jobs = new LinkedHashMap<>();
        final Set<String> visited = new HashSet<>();

        Scan(LocalDate today, ScanStats stats) {
            this.today = today;
            this.stats = stats;
        }

        String get(String url) throws IOException {
            URI uri = URI.create(url);
            if (!start.getScheme().equalsIgnoreCase(uri.getScheme()) ||
                    !allowedHost(uri))
                throw new IOException(code + ": link fuori dal portale");
            if (!visited.add(url) || visited.size() > 300)
                throw new IOException(code + ": ciclo o limite richieste");
            if (visited.size() > 1) {
                try { Thread.sleep(delay); }
                catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    throw new IOException(code + ": interruzione", e);
                }
            }
            var response = Jsoup.connect(url).userAgent("JobTracker/0.1").header("Accept-Language","it-IT,it")
                    .ignoreContentType(true).followRedirects(false).maxBodySize(10000000).timeout(20000).execute();
            if (response.statusCode() == 301 || response.statusCode() == 302) {
                String location = response.header("Location");
                if (location == null) throw new IOException(code + ": destinazione assente");
                return get(uri.resolve(location).toString());
            }
            if (response.statusCode() != 200) throw new IOException(code + ": HTTP " + response.statusCode());
            stats.pageRead();
            return response.body();
        }

        Document read(String url) throws IOException { return Jsoup.parse(get(url), url); }

        void add(String id, String title, String city, LocalDate date, String url, String ral) throws IOException {
            if (id.isBlank() || title.isBlank() || url.isBlank()) throw new IOException(code + ": annuncio incompleto");
            if (jobs.containsKey(id)) return;
            if (date == null && !undated) throw new IOException(code + ": data di pubblicazione assente");
            boolean accepted = (date == null || today.equals(date)) &&
                    !title.toLowerCase(Locale.ITALIAN).contains("candidatura spontanea");
            stats.classified(accepted);
            if (accepted) jobs.put(id, new JobOffer(code.toLowerCase(Locale.ROOT) + "-" + id,
                    title.strip(), city.strip(), date, url, ral, code));
        }
    }
}
