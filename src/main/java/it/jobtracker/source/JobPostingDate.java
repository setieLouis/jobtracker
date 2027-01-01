package it.jobtracker.source;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import org.jsoup.nodes.Document;

final class JobPostingDate {
    private static final ObjectMapper JSON = new ObjectMapper();
    private JobPostingDate() {}

    static LocalDate read(Document page) {
        for (var script : page.select("script[type=application/ld+json]")) {
            JsonNode root;
            try { root = JSON.readTree(script.data()); }
            catch (IOException ignored) { continue; }
            if (root == null) continue;
            for (var node : root.findParents("datePosted")) {
                if (!"JobPosting".equals(node.path("@type").asText())) continue;
                try { return LocalDate.parse(node.path("datePosted").asText().split("T", 2)[0]); }
                catch (DateTimeParseException ignored) { }
            }
        }
        return null;
    }
}
