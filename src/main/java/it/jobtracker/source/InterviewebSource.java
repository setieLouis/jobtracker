package it.jobtracker.source;

import it.jobtracker.model.JobOffer;
import java.io.IOException;
import java.net.URI;
import java.time.LocalDate;
import java.util.*;
import java.util.regex.Pattern;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;

/** Lettura condivisa dei portali italiani Intervieweb. */
abstract class InterviewebSource implements JobSource {
    private static final Pattern PATH = Pattern.compile("/jobs/[^/]+-([0-9]+)/it/?");
    private final String company;
    private final String prefix;
    private final URI base;
    private final long delay;

    InterviewebSource(String company, String prefix, URI base, long delay) {
        this.company = company;
        this.prefix = prefix;
        this.base = base;
        this.delay = delay;
    }

    @Override public String name() { return company; }
    @Override public boolean acceptsUndated() { return true; }

    private Document read(URI uri) throws IOException {
        var response = Jsoup.connect(uri.toString()).userAgent("JobTracker/0.1")
                .header("Accept-Language", "it-IT,it").timeout(20000).followRedirects(false).execute();
        if (response.statusCode() != 200) throw new IOException(company + " HTTP " + response.statusCode());
        return response.parse();
    }

    @Override public List<JobOffer> fetchJobs(LocalDate today) throws IOException {
        return fetchJobs(today, new ScanStats());
    }

    @Override public List<JobOffer> fetchJobs(LocalDate today, ScanStats stats) throws IOException {
        var page = read(base.resolve("/it/career"));
        stats.pageRead();
        var list = page.selectFirst("#tab-annunci");
        if (list == null) throw new IOException("Elenco " + company + " non riconosciuto");
        var cards = list.select(".vacancy__render");
        if (cards.isEmpty() && !list.text().matches("(?is).*nessun[ao]? (annuncio|posizione|offerta).*"))
            throw new IOException("Formato annunci " + company + " non riconosciuto");
        if (list.selectFirst(".pagination, a[rel=next], [onclick*=researchAnnounces]") != null)
            throw new IOException(company + " richiede ulteriori pagine di risultati");
        var offers = new ArrayList<JobOffer>();
        var seen = new HashSet<String>();
        for (var card : cards) {
            var link = card.selectFirst(".vacancy__title a[href]");
            var location = card.selectFirst("[title=Sede]");
            if (link == null || link.text().isBlank() || location == null)
                throw new IOException("Scheda " + company + " incompleta");
            URI url;
            try {
                url = URI.create(link.absUrl("href"));
            } catch (IllegalArgumentException invalid) {
                throw new IOException("Link non valido per " + company, invalid);
            }
            var path = PATH.matcher(Objects.toString(url.getRawPath(), ""));
            if (!base.getAuthority().equalsIgnoreCase(url.getAuthority())
                    || !base.getScheme().equalsIgnoreCase(url.getScheme()) || !path.matches())
                throw new IOException("Link " + company + " non riconosciuto");
            String id = prefix + "-" + path.group(1);
            if (!seen.add(id)) continue;
            String place = location.ownText().strip();
            if (!place.matches("(?i)(.*\\s)?Italia")) {
                stats.classified(false);
                continue;
            }
            try {
                Thread.sleep(delay);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IOException("Scansione " + company + " interrotta", e);
            }
            var detail = read(url);
            if (detail.selectFirst("meta[property=og:title]") == null)
                throw new IOException("Dettaglio " + company + " non riconosciuto per " + id);
            LocalDate date = JobPostingDate.read(detail);
            boolean accepted = date == null || today.equals(date);
            stats.classified(accepted);
            if (!accepted) continue;
            String city = place.replaceFirst("(?i)Italia$", "").strip();
            offers.add(new JobOffer(id, link.text(), city.isEmpty() ? "" : city + ", IT",
                    date, url.toString(), AnnualSalary.ral(detail), name()));
        }
        return offers;
    }
}
