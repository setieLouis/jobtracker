package it.jobtracker.source;

import java.io.IOException;
import java.util.regex.Pattern;

final class MediolanumSource extends PortalSource {
    private static final Pattern LOCATION = Pattern.compile("(?iu)sede (?:di lavoro|lavorativa)\\s*:?\\s*([\\p{L} '’.-]+?)\\s*[(][A-Z]{2}[)]");

    MediolanumSource(String url, long delay) { super("MEDIOLANUM", url, true, delay); }

    @Override void collect(Scan scan) throws IOException {
        var list = scan.read(start.toString());
        var links = list.select("a[data-tag=linkResult]");
        if (links.isEmpty()) throw new IOException("Elenco Mediolanum non riconosciuto");
        for (var link : links) {
            if (link.text().equalsIgnoreCase("Candidatura spontanea")) {
                scan.stats.classified(false);
                continue;
            }
            String id = field(link.attr("href"), "JobDetails[.]aspx[?]site=5&id=([0-9]+)");
            String url = start.resolve("JobDetails.aspx?site=5&id=" + id).toString();
            if (scan.visited.contains(url)) continue;
            var detail = scan.read(url);
            if (detail.selectFirst("[data-tag=btnAddToSavedJobs]") == null)
                throw new IOException("Dettaglio Mediolanum non riconosciuto per " + id);
            var match = LOCATION.matcher(detail.text());
            String city = match.find() ? match.group(1).strip() + ", IT" : "";
            scan.add(id, link.text(), city, JobPostingDate.read(detail), url, AnnualSalary.ral(detail));
        }
    }
}
