package it.jobtracker.source;

import java.io.IOException;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.HashSet;

final class IfisSource extends PortalSource {
    IfisSource(String url, long delay) { super("BANCA_IFIS", url, false, delay); }

    @Override void collect(Scan scan) throws IOException {
        String next = start.toString();
        var seen = new HashSet<String>();
        for (int n = 1; !next.isEmpty(); n++) {
            var page = scan.read(next);
            var cards = page.select(".list_card:has(a[href*=JobID])");
            if (cards.isEmpty() && !page.text().contains("Nessun risultato"))
                throw new IOException("Elenco Banca Ifis non riconosciuto");
            for (var card : cards) {
                String url = card.select("a[href*=JobID]").attr("abs:href");
                String id = field(url, "JobID=([0-9]+)");
                if (!seen.add(id)) continue;
                var date = LocalDate.parse(required(card, ".pub-date"), DateTimeFormatter.ofPattern("dd/MM/uuuu"));
                String ral = date.equals(scan.today) ? AnnualSalary.ral(scan.read(url)) : null;
                scan.add(id, required(card, "h4 a"), optional(card, ".location"), date, url, ral);
            }
            next = page.select(".pager a[aria-label=" + (n + 1) + "][href*=PagerAnnunci]").attr("abs:href");
        }
    }
}
