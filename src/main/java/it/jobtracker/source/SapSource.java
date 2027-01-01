package it.jobtracker.source;

import java.io.IOException;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.*;

final class SapSource extends PortalSource {
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("EEE MMM d HH:mm:ss z uuuu", Locale.ENGLISH);

    SapSource(String code, String url, long delay) { super(code, url, false, delay); }

    @Override void collect(Scan scan) throws IOException {
        var seen = new HashSet<String>();
        int offset = 0;
        while (true) {
            var page = scan.read(start + "&startrow=" + offset);
            var links = page.select("a.jobTitle-link[href*=/job/]");
            if (links.isEmpty()) {
                if (offset == 0 && page.selectFirst("#noresults, .noResults") != null) return;
                throw new IOException(code + ": elenco non riconosciuto");
            }
            int before = seen.size();
            for (var link : links) {
                String url = link.absUrl("href");
                String id = field(url, "/([0-9]+)/?(?:[?].*)?$");
                if (link.text().isBlank() || !seen.add(id)) continue;
                if (link.text().toLowerCase(Locale.ITALIAN).contains("candidatura spontanea")) {
                    scan.stats.classified(false);
                    continue;
                }
                var detail = scan.read(url);
                String date = detail.select("meta[itemprop=datePosted]").attr("content");
                String city = required(detail, "#job-location .jobGeoLocation");
                if (!city.matches(".*,[ ]*IT(?:,.*)?")) {
                    scan.stats.classified(false);
                    continue;
                }
                scan.add(id, link.text(), city.replaceFirst(", IT,.*", ", IT"),
                        LocalDate.parse(date, DATE), url, AnnualSalary.ral(detail));
            }
            if (seen.size() == before) throw new IOException(code + ": pagina ripetuta");
            int next = Integer.MAX_VALUE;
            for (var a : page.select("a[href*=startrow]")) {
                int n = Integer.parseInt(field(a.attr("href"), "startrow=([0-9]+)"));
                if (n > offset) next = Math.min(next, n);
            }
            if (next == Integer.MAX_VALUE) return;
            offset = next;
        }
    }
}
