package it.jobtracker.source;

import java.io.IOException;
import org.jsoup.Jsoup;

final class CherrySource extends PortalSource {
    CherrySource(String url, long delay) { super("CHERRY_BANK", url, true, delay); }

    @Override void collect(Scan scan) throws IOException {
        var page = scan.read(start.toString());
        var cards = page.select("article.cb-job-card");
        if (cards.isEmpty()) throw new IOException("Elenco Cherry Bank non riconosciuto");
        for (var card : cards) {
            String title = required(card, ".cb-job-title");
            var modal = page.getElementById(card.select("button[data-target]").attr("data-target"));
            if (modal == null || !required(modal, ".cb-modal-title").equals(title))
                throw new IOException("Modulo Cherry Bank non associato alla posizione");
            String id = field(modal.select("iframe.cb-job-iframe").attr("src"), "[?&]IdForm=([0-9]+)");
            String city = optional(card, ".cb-job-meta li:nth-child(2)");
            scan.add(id, title, city, null, start.toString(), AnnualSalary.ral(Jsoup.parse(modal.html())));
        }
    }
}
