package it.jobtracker.source;

import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import org.jsoup.Jsoup;

final class ProfiloSource extends PortalSource {
    ProfiloSource(String url, long delay) { super("BANCA_PROFILO", url, true, delay); }

    @Override void collect(Scan scan) throws IOException {
        var page = scan.read(start.toString());
        var cards = page.select("#accordion-1 .accordion-item[id]");
        if (cards.isEmpty()) throw new IOException("Elenco Banca Profilo non riconosciuto");
        for (var card : cards) {
            String title = required(card, ".accordion-title");
            String anchor = card.id();
            String id = UUID.nameUUIDFromBytes(anchor.getBytes(StandardCharsets.UTF_8)).toString();
            String fragment = URLEncoder.encode(anchor, StandardCharsets.UTF_8).replace("+", "%20");
            scan.add(id, title, "", null, start + "#" + fragment,
                    AnnualSalary.ral(Jsoup.parse(card.select(".text--big").html())));
        }
    }
}
