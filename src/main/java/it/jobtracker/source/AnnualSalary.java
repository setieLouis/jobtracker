package it.jobtracker.source;

import java.util.regex.Pattern;
import org.jsoup.nodes.Document;

final class AnnualSalary {
    private AnnualSalary() {}

    private static final String AMOUNT = "(?:€|EUR)?\\s*\\d{1,3}(?:[. ]\\d{3}|\\d{2,3})"
            + "(?:,\\d{2})?(?:\\s*(?:€|euro\\b|EUR\\b))?";
    private static final Pattern RAL = Pattern.compile(
            "(?iu)\\b(?:retribuzione\\s+annua(?:le)?\\s+lorda|RAL)\\b\\s*[:=–-]?\\s*"
            + "((?:(?:a partire da|fino a|compresa tra|tra|da|di|minima di|pari a|circa)\\s+)?"
            + AMOUNT + "(?:\\s*(?:[-–—]|a|e)\\s*" + AMOUNT + ")?)(?![\\d.,]\\d|\\w)");

    static String ral(Document page) {
        var match = RAL.matcher(page.text().replace('\u00a0', ' ').replace('\u202f', ' '));
        return match.find() ? match.group(1).strip() : null;
    }
}
