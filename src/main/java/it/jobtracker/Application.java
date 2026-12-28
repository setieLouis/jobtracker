package it.jobtracker;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.util.Map;
import java.util.Properties;
import java.time.ZoneId;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@EnableScheduling
public class Application {
    public static final String ZONE = "Europe/Rome";

    public static void main(String[] args) throws IOException {
        if (java.util.Arrays.asList(args).contains("--telegram-check")) {
            try {
                it.jobtracker.telegram.TelegramClient.configured().check();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IOException("Verifica Telegram interrotta");
            }
            return;
        }
        var app = new SpringApplication(Application.class);
        if (System.getenv("MONGODB_URI") == null) {
            app.setDefaultProperties(localMongoDefaults(Path.of("atlas-credentials.env")));
        }
        var context = app.run(args);
        if (context.getEnvironment().matchesProfiles("batch")) {
            context.close();
        }
    }

    static Map<String, Object> localMongoDefaults(Path file) throws IOException {
        if (Files.notExists(file)) return Map.of();
        var properties = new Properties();
        try (var reader = Files.newBufferedReader(file)) {
            properties.load(reader);
        }
        var uri = properties.getProperty("MONGODB_URI", "").strip();
        if (uri.length() >= 2 && (uri.startsWith("\"") || uri.startsWith("'"))
                && uri.charAt(0) == uri.charAt(uri.length() - 1)) {
            uri = uri.substring(1, uri.length() - 1);
        }
        if (!uri.startsWith("mongodb+srv://") && !uri.startsWith("mongodb://")) {
            throw new IllegalArgumentException("MONGODB_URI mancante o non valida in " + file);
        }
        return Map.of("MONGODB_URI", uri);
    }

    @Bean
    Clock clock() {
        return Clock.system(ZoneId.of(ZONE));
    }
}
