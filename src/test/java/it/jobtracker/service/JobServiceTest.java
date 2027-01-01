package it.jobtracker.service;

import de.bwaldvogel.mongo.MongoServer;
import de.bwaldvogel.mongo.backend.memory.MemoryBackend;
import it.jobtracker.model.JobOffer;
import it.jobtracker.repository.JobRepository;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Date;
import org.bson.Document;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(properties = "jobs.cron=-")
@ActiveProfiles("mock")
class JobServiceTest {
    private static final MongoServer server = new MongoServer(new MemoryBackend());

    @DynamicPropertySource
    static void configureMongo(DynamicPropertyRegistry registry) {
        var address = server.bind();
        registry.add("spring.data.mongodb.uri", () -> "mongodb://127.0.0.1:" + address.getPort() + "/jobtracker");
    }

    @AfterAll
    static void shutdown() {
        server.shutdownNow();
    }

    @Autowired MongoTemplate mongo;
    @Autowired JobRepository repository;

    @Test
    void startupImportsOnlyTodaysSamples() {
        assertThat(mongo.getCollection("job_offers").distinct("title", new Document("_id", java.util.regex.Pattern.compile("^intesa-")), String.class))
                .containsExactlyInAnyOrder("Java Developer", "Data Analyst");
    }

    @Test
    void duplicateDoesNotRenewExpiration() {
        var offer = new JobOffer("test-1", "Java Developer", "Roma", LocalDate.of(2026, 1, 2));
        var now = Instant.now().truncatedTo(java.time.temporal.ChronoUnit.MILLIS);
        assertThat(repository.saveIfAbsent(offer, now)).isTrue();
        assertThat(repository.saveIfAbsent(offer, now.plusSeconds(60))).isFalse();
        var saved = mongo.getCollection("job_offers").find(new Document("_id", offer.id())).first();
        assertThat(saved).containsEntry("createdAt", Date.from(now)).containsEntry("publishedOn", "2026-01-02");
    }

    @Test
    void savesUrlAndBackfillsOlderDocumentsWithoutRenewingExpiration() {
        var now = Instant.parse("2026-12-28T10:00:00Z");
        var offer = new JobOffer("test-url", "Java", "Roma", LocalDate.of(2026, 12, 28),
                "https://example.org/job/Java/123/");
        var collection = mongo.getCollection("job_offers");
        var filter = new Document("_id", offer.id());
        assertThat(repository.saveIfAbsent(offer, now)).isTrue();
        assertThat(collection.find(filter).first()).containsEntry("url", offer.url());
        collection.updateOne(filter, new Document("$unset", new Document("url", "")));
        assertThat(repository.saveIfAbsent(offer, now.plusSeconds(60))).isFalse();
        assertThat(collection.find(filter).first()).containsEntry("url", offer.url())
                .containsEntry("createdAt", Date.from(now));
    }

    @Test
    void backfillsMissingRalWithoutChangingFirstSeen() {
        var now = Instant.now().truncatedTo(java.time.temporal.ChronoUnit.MILLIS);
        var date = LocalDate.of(2026, 12, 28);
        var offer = new JobOffer("test-ral", "Expert", "Roma", date, null, "a partire da 60.000 €");
        var collection = mongo.getCollection("job_offers");
        var filter = new Document("_id", offer.id());
        assertThat(repository.saveIfAbsent(new JobOffer(offer.id(), "Expert", "Roma", date), now)).isTrue();
        assertThat(collection.find(filter).first()).containsEntry("ral", null);
        assertThat(repository.saveIfAbsent(offer, now.plusSeconds(60))).isFalse();
        assertThat(collection.find(filter).first()).containsEntry("ral", offer.ral())
                .containsEntry("createdAt", Date.from(now));
    }

    @Test
    void createsDailyTtlIndex() {
        assertThat(mongo.getCollection("job_offers").listIndexes()).anySatisfy(index -> {
            assertThat(index.get("key")).isEqualTo(new Document("createdAt", 1));
            assertThat(((Number) index.get("expireAfterSeconds")).longValue()).isEqualTo(86400);
        });
    }

    @Test
    void keepsBanksDistinctAndStoresUniCreditPayAsRal() {
        var date = LocalDate.of(2026, 12, 31);
        var now = Instant.now();
        var uni = new JobOffer("unicredit-123", "Developer", "Roma, IT", date, null,
                "€ 60.000 - € 70.000", "UNICREDIT");
        var intesa = new JobOffer("test-intesa-123", "Developer", "Roma, IT", date);
        assertThat(repository.saveIfAbsent(intesa, now)).isTrue();
        assertThat(repository.saveIfAbsent(uni, now)).isTrue();
        var collection = mongo.getCollection("job_offers");
        assertThat(collection.find(new Document("_id", uni.id())).first()).containsEntry("company", "UNICREDIT")
                .containsEntry("ral", "€ 60.000 - € 70.000").doesNotContainKey("retribution");
        assertThat(collection.find(new Document("_id", intesa.id())).first()).containsEntry("company", "INTESA");
    }

    @Test
    void undatedFinecoOfferSurvivesExpiryWithoutRepeatedNotifications() {
        var offer = new JobOffer("fineco-42", "Analista", "Milano, IT", null,
                "https://finecobank.intervieweb.it/jobs/analista-42/it/", null, "FINECO");
        var now = Instant.now();
        var key = new Document("_id", offer.id());
        assertThat(repository.saveIfAbsent(offer, now)).isTrue();
        var jobs = mongo.getCollection("job_offers");
        assertThat(jobs.find(key).first()).containsEntry("company", "FINECO").doesNotContainKey("publishedOn");
        jobs.deleteOne(key);
        assertThat(repository.saveIfAbsent(offer, now.plusSeconds(90000))).isFalse();
        assertThat(jobs.countDocuments(key)).isZero();
    }
}
