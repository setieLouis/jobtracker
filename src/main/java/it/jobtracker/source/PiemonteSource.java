package it.jobtracker.source;

import java.io.IOException;
import org.jsoup.Jsoup;

final class PiemonteSource extends InterviewebFeedSource {
    PiemonteSource(String url, long delay) {
        super("BANCA_PIEMONTE", url, "zinrec.intervieweb.it", delay);
    }

    @Override String feedUrl(String html) throws IOException {
        var script = Jsoup.parse(html).select("script[src*=announces_js.php]").attr("src");
        if (!script.startsWith("https://zinrec.intervieweb.it/integration/announces_js.php?")
                || !script.contains("LAC=bancadelpiemontespa"))
            throw new IOException("Widget Banca del Piemonte assente");
        String key = field(script, "[?&]k=([a-zA-Z0-9_-]+)(?:&|$)");
        return "https://zinrec.intervieweb.it/annunci.php?lang=it&d=bancadelpiemonte.it&k="
                + key + "&format=json_en&LAC=bancadelpiemontespa";
    }
}
