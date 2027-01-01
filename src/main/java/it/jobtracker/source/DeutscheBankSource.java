package it.jobtracker.source;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.net.URLEncoder;
import java.time.LocalDate;
import java.util.LinkedHashSet;
import static java.nio.charset.StandardCharsets.UTF_8;

final class DeutscheBankSource extends PortalSource {
    private static final ObjectMapper JSON = new ObjectMapper();

    DeutscheBankSource(String url, long delay) { super("DEUTSCHE_BANK", url, false, delay); }

    @Override void collect(Scan scan) throws IOException {
        int first = 1;
        while (true) {
            String query = """
                    {"LanguageCode":"EN","SearchParameters":{"FirstItem":%d,"CountItem":100},
                     "SearchCriteria":[{"CriterionName":"PositionLocation.Country","CriterionValue":"86"}]}
                    """.formatted(first).replace("\n", "");
            var result = JSON.readTree(scan.get(start + "?data=" + URLEncoder.encode(query, UTF_8))).path("SearchResult");
            int total = result.path("SearchResultCountAll").asInt(-1);
            var items = result.path("SearchResultItems");
            if (total < 0 || !items.isArray() || (items.isEmpty() && first <= total))
                throw new IOException("Catalogo Deutsche Bank incompleto");
            for (var item : items) {
                var job = item.path("MatchedObjectDescriptor");
                var cities = new LinkedHashSet<String>();
                for (var place : job.path("PositionLocation"))
                    if ("IT".equals(place.path("CountryCode").asText()))
                        cities.add(place.path("CityName").asText(""));
                if (cities.isEmpty()) throw new IOException("Filtro Italia Deutsche Bank non rispettato");
                String url = job.path("ApplyURI").path(0).asText("");
                if (!url.startsWith("https://db.wd3.myworkdayjobs.com/"))
                    throw new IOException("Link Deutsche Bank inatteso");
                cities.remove("");
                cities.add("IT");
                scan.add(job.path("PositionID").asText(""), job.path("PositionTitle").asText(""),
                        String.join(", ", cities), LocalDate.parse(job.path("PublicationStartDate").asText()), url, null);
            }
            first += items.size();
            if (first > total) return;
        }
    }
}
