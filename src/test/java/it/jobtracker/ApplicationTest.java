package it.jobtracker;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.*;

class ApplicationTest {
    @Test
    void loadsOnlyMongoUriAndHandlesQuotes(@TempDir Path dir) throws IOException {
        var file = dir.resolve("atlas-credentials.env");
        assertThat(Application.localMongoDefaults(file)).isEmpty();
        var uri = "mongodb+srv://user:pass@example.invalid/?retryWrites=true&w=majority";
        for (String quote : new String[]{"", "'", "\""}) {
            Files.writeString(file, "OTHER=ignored\nMONGODB_URI=" + quote + uri + quote);
            assertThat(Application.localMongoDefaults(file)).hasSize(1).containsEntry("MONGODB_URI", uri);
        }
        Files.writeString(file, "MONGODB_URI=invalid");
        assertThatIllegalArgumentException().isThrownBy(() -> Application.localMongoDefaults(file));
    }
}
