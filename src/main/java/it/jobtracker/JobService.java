package it.jobtracker;

import java.io.IOException;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

@Service
class JobService {
    private static final Logger log = LoggerFactory.getLogger(JobService.class);
    private final JobSource source;
    private final JdbcTemplate db;
    private final Clock clock;

    JobService(JobSource source, JdbcTemplate db, Clock clock) {
        this.source = source;
        this.db = db;
        this.clock = clock;
    }

    @EventListener(ApplicationReadyEvent.class)
    @Scheduled(cron = "${jobs.cron}", zone = Application.ZONE)
    public synchronized void refresh() {
        var now = clock.instant();
        var today = LocalDate.ofInstant(now, clock.getZone());
        java.util.List<JobOffer> offers;
        try {
            offers = source.fetchJobs(today);
        } catch (IOException e) {
            log.error("Importazione fallita, nuovo tentativo alla prossima esecuzione", e);
            return;
        }
        int inserted = 0;
        for (var job : offers) {
            if (!today.equals(job.publishedOn())) continue;
            inserted += db.update("""
                    INSERT INTO offers (external_id, title, city, published_on, first_seen)
                    SELECT ?, ?, ?, ?, ?
                    WHERE NOT EXISTS (SELECT 1 FROM offers WHERE external_id = ?)
                    """, job.id(), job.title(), job.city(), today, now, job.id());
        }
        log.info("Offerte | lette {} | nuove {} | data {}", offers.size(), inserted, today);
    }

    @Scheduled(fixedDelay = 60000)
    public void cleanup() {
        db.update("DELETE FROM offers WHERE first_seen <= ?", clock.instant().minus(Duration.ofHours(24)));
    }
}
