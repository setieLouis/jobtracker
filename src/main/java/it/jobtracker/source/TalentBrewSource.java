package it.jobtracker.source;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.time.LocalDate;
import java.util.*;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;

final class TalentBrewSource extends PortalSource {
    private static final ObjectMapper JSON = new ObjectMapper();

    TalentBrewSource(String code, String url, long delay) { super(code, url, false, delay); }

    @Override void collect(Scan scan) throws IOException {
        String next = start.toString();
        Set<String> seen = new HashSet<>();
        int total = -1;
        for (int page = 1; ; page++) {
            var results = scan.read(next).selectFirst("#search-results");
            if (results == null || page != Integer.parseInt(results.attr("data-current-page")))
                throw new IOException(code + ": pagina inattesa");
            if (page == 1) total = Integer.parseInt(results.attr("data-total-job-results"));
            for (var link : results.select("a[data-job-id][href*=/job/]")) {
                String id = link.attr("data-job-id");
                if (!id.matches("[0-9]+")) throw new IOException(code + ": ID inatteso");
                if (!seen.add(id)) continue;
                String url = link.absUrl("href");
                var job = posting(scan.read(url));
                var cities = new LinkedHashSet<String>();
                for (var location : job.path("jobLocation")) {
                    var address = location.path("address");
                    String country = address.path("addressCountry").asText();
                    if ("IT".equals(country) || "Italy".equals(country)) {
                        String city = address.path("addressLocality").asText("");
                        if (city.contains("Default Legacy Site")) city = address.path("addressRegion").asText("");
                        cities.add(city);
                    }
                }
                if (cities.isEmpty()) throw new IOException(code + ": sede italiana assente");
                cities.remove("");
                cities.add("IT");
                scan.add(id, Jsoup.parse(job.path("title").asText("")).text(), String.join(", ", cities),
                        LocalDate.parse(job.path("datePosted").asText().split("T", 2)[0]), url,
                        AnnualSalary.ral(Jsoup.parse(job.path("description").asText(""))));
            }
            if (page >= Integer.parseInt(results.attr("data-total-pages"))) break;
            next = results.select("a.next[href]").attr("abs:href");
            if (next.isBlank()) throw new IOException(code + ": pagina successiva assente");
        }
        if (seen.size() != total) throw new IOException(code + ": elenco incompleto");
    }

    private JsonNode posting(Document detail) throws IOException {
        for (var script : detail.select("script[type=application/ld+json]")) {
            var node = JSON.readTree(script.data());
            if ("JobPosting".equals(node.path("@type").asText())) return node;
        }
        throw new IOException(code + ": scheda assente");
    }
}
