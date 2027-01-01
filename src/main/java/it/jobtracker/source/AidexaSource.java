package it.jobtracker.source;

import java.io.IOException;
import java.util.regex.Pattern;

final class AidexaSource extends PortalSource {
    AidexaSource(String url, long delay) { super("AIDEXA", url, true, delay); }

    @Override void collect(Scan scan) throws IOException {
        var page = scan.read(start.toString());
        var links = page.select("a[href*=/job_posting/]");
        if (links.isEmpty() && !page.text().contains("Nessuna posizione aperta"))
            throw new IOException("Elenco AideXa non riconosciuto");
        for (var link : links) {
            String url = link.absUrl("href");
            if (scan.visited.contains(url)) continue;
            String id = field(url, "-([0-9]+)/?$");
            var detail = scan.read(url);
            var place = Pattern.compile("[(]([^,()]+), [A-Z]{2}, Italia[)]").matcher(detail.text());
            scan.add(id, required(detail, "h1"), place.find() ? place.group(1) + ", IT" : "",
                    JobPostingDate.read(detail), url, AnnualSalary.ral(detail));
        }
    }
}
