package it.jobtracker.source;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import it.jobtracker.model.JobOffer;
import org.jsoup.Jsoup;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.*;

import static java.nio.charset.StandardCharsets.UTF_8;

class OracleSource implements JobSource {
    private final String company;
    private final String site;
    private final String detail;
    private static final String API = "/hcmRestApi/resources/latest/recruitingCEJobRequisitions";
    private static final ObjectMapper JSON = new ObjectMapper();
    private final HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
    private final URI base;
    private final long delay;

    OracleSource(String company, URI base, String site, String slug, long delay) {
        this.company = company;
        this.site = site;
        this.detail = "/hcmUI/CandidateExperience/it/sites/" + slug + "/job/";
        this.base = base;
        this.delay = delay;
    }

    @Override public String name() { return company; }

    @Override public List<JobOffer> fetchJobs(LocalDate today) throws IOException {
        return fetchJobs(today, new ScanStats());
    }

    private String employer(String description) {
        if (company.equals("ICCREA")) {
            String text = description.replace('\u00a0', ' ').toLowerCase(Locale.ITALIAN);
            for (String city : List.of("Roma", "Milano")) {
                String lower = city.toLowerCase(Locale.ITALIAN);
                if (text.matches("(?s).*\\b(?:bcc|credito cooperativo di) " + lower + "\\b.*"))
                    return "BCC " + city;
            }
        }
        return company;
    }

    private JsonNode page(int offset) throws IOException {
        String finder = "findReqs;siteNumber=" + site + ",facetsList=LOCATIONS,limit=25,offset=" + offset
                + ",sortBy=POSTING_DATES_DESC";
        var url = base.resolve(API + "?finder=" + URLEncoder.encode(finder, UTF_8)
                + "&onlyData=true&expand=requisitionList.secondaryLocations");
        var request = HttpRequest.newBuilder(url).timeout(Duration.ofSeconds(20))
                .header("Accept-Language", "it-IT,it").header("User-Agent", "JobTracker/0.1").build();
        try {
            if (offset > 0) Thread.sleep(delay);
            var response = client.send(request, HttpResponse.BodyHandlers.ofString(UTF_8));
            if (response.statusCode() != 200) throw new IOException(company + " HTTP " + response.statusCode());
            var result = JSON.readTree(response.body()).path("items").path(0);
            if (!result.path("requisitionList").isArray() || result.path("TotalJobsCount").asInt(-1) < 0)
                throw new IOException("Elenco " + company + " non riconosciuto");
            return result;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("Scansione " + company + " interrotta", e);
        }
    }

    @Override public List<JobOffer> fetchJobs(LocalDate today, ScanStats stats) throws IOException {
        var offers = new ArrayList<JobOffer>();
        var seen = new HashSet<String>();
        int offset = 0;
        while (true) {
            var result = page(offset);
            stats.pageRead();
            int total = result.path("TotalJobsCount").asInt();
            var jobs = result.path("requisitionList");
            int before = seen.size();
            for (var job : jobs) {
                String id = job.path("Id").asText("");
                if (!id.matches("[0-9]+")) throw new IOException("ID " + company + " non valido");
                if (!seen.add(id)) continue;
                LocalDate date;
                try {
                    date = LocalDate.parse(job.path("PostedDate").asText(""));
                } catch (DateTimeParseException e) {
                    stats.missingDate();
                    continue;
                }
                boolean accepted = today.equals(date) && "IT".equals(job.path("PrimaryLocationCountry").asText());
                stats.classified(accepted);
                if (!accepted) continue;
                String title = job.path("Title").asText("").strip();
                if (title.isEmpty()) throw new IOException("Titolo " + company + " mancante per " + id);
                var places = new LinkedHashSet<String>();
                places.add(job.path("PrimaryLocation").asText("").strip());
                for (var location : job.path("secondaryLocations"))
                    places.add(location.path("Name").asText("").strip());
                places.remove("");
                String description = job.path("ShortDescriptionStr").asText("");
                offers.add(new JobOffer(company.toLowerCase(Locale.ROOT) + "-" + id, title, String.join(" - ", places), date,
                        base.resolve(detail + id).toString(), AnnualSalary.ral(Jsoup.parse(description)), employer(description)));
            }
            if (offset < total && seen.size() == before) throw new IOException("Paginazione " + company + " incompleta");
            offset += jobs.size();
            if (offset >= total) return offers;
        }
    }
}
