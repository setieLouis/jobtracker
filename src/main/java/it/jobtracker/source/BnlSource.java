package it.jobtracker.source;

import java.io.IOException;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

final class BnlSource extends PortalSource {
    BnlSource(String url, long delay) { super("BNL", url, false, delay); }

    @Override void collect(Scan scan) throws IOException {
        String next = start.toString();
        while (!next.isEmpty()) {
            var page = scan.read(next);
            if (page.selectFirst("#checkbox-bnl[checked]") == null)
                throw new IOException("Filtro BNL assente");
            var links = page.select(".crd__content a[href*=/it/jobs/]");
            if (links.isEmpty() && !page.text().contains("Nessuna offerta"))
                throw new IOException("Elenco BNL non riconosciuto");
            for (var link : links) {
                String url = link.absUrl("href");
                if (scan.visited.contains(url)) continue;
                String city = required(link.closest(".crd__content"), ".crd__location");
                if (!city.startsWith("IT-")) {
                    scan.stats.classified(false);
                    continue;
                }
                var detail = scan.read(url);
                String id = field(detail.body().className(), "postid-([0-9]+)");
                var date = LocalDate.parse(required(detail, ".single__time"),
                        DateTimeFormatter.ofPattern("MMMM d, uuuu", Locale.ENGLISH));
                scan.add(id, link.text(), city.replaceFirst("^IT-[^-]+-", "") + ", IT",
                        date, url, AnnualSalary.ral(detail));
            }
            next = page.select("a.page-number[rel=next]").attr("abs:href");
        }
    }
}
