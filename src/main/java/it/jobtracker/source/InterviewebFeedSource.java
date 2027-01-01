package it.jobtracker.source;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.net.URI;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import org.jsoup.Jsoup;

class InterviewebFeedSource extends PortalSource {
    private final String host;

    InterviewebFeedSource(String code, String url, String host, long delay) {
        super(code, url, false, delay);
        this.host = host;
    }

    @Override boolean allowedHost(URI uri) {
        return super.allowedHost(uri) || host.equals(uri.getAuthority());
    }

    String feedUrl(String html) throws IOException {
        return field(html, "jsonUrl\\s*=\\s*\"(https://mediobanca[.]intervieweb[.]it/annunci[.]php[?][^\"]+)\"");
    }

    @Override void collect(Scan scan) throws IOException {
        String url = feedUrl(scan.get(start.toString()));
        var data = new ObjectMapper().readTree(scan.get(url));
        if (!data.isArray()) throw new IOException("Catalogo Intervieweb non valido");
        for (var job : data) {
            if (job.path("nation").asText("").isBlank()) throw new IOException("Paese mancante");
            if (!"Italia".equals(job.path("nation").asText())) {
                scan.stats.classified(false);
                continue;
            }
            var date = LocalDate.parse(job.path("published").asText().split(" ")[0],
                    DateTimeFormatter.ofPattern("dd-MM-uuuu"));
            String detail = job.path("url").asText();
            if (!host.equals(URI.create(detail).getAuthority()) || !"https".equals(URI.create(detail).getScheme()))
                throw new IOException("URL Intervieweb non riconosciuto");
            scan.add(job.path("id").asText(""), job.path("title").asText(), job.path("city").asText(""),
                    date, detail, AnnualSalary.ral(Jsoup.parse(job.path("description").asText(""))));
        }
    }
}
