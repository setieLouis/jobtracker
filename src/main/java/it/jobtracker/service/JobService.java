package it.jobtracker.service;

import it.jobtracker.Application;
import it.jobtracker.model.JobOffer;
import it.jobtracker.repository.JobRepository;
import it.jobtracker.source.JobSource;

import java.io.IOException;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

@Service
class JobService {
    private static final Logger log = LoggerFactory.getLogger(JobService.class);
    private final JobSource source;
    private final JobRepository repository;
    private final Clock clock;

    JobService(JobSource source, JobRepository repository, Clock clock) {
        this.source = source;
        this.repository = repository;
        this.clock = clock;
    }

    @EventListener(ApplicationReadyEvent.class)
    @Scheduled(cron = "${jobs.cron}", zone = Application.ZONE)
    public synchronized void refresh() {
        var now = clock.instant();
        var today = LocalDate.ofInstant(now, clock.getZone());
        List<JobOffer> offers;
        try {
            offers = source.fetchJobs(today);
        } catch (IOException e) {
            log.error("Importazione fallita, nuovo tentativo alla prossima esecuzione", e);
            return;
        }
        int inserted = 0;
        for (var job : offers) {
            if (!today.equals(job.publishedOn())) continue;
            if (repository.saveIfAbsent(job, now)) inserted++;
        }
        log.info("Offerte | lette {} | nuove {} | data {}", offers.size(), inserted, today);
    }

    @Scheduled(fixedDelay = 60000)
    public void cleanup() {
        repository.deleteSeenOnOrBefore(clock.instant().minus(Duration.ofHours(24)));
    }
}
