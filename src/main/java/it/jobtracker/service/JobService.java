package it.jobtracker.service;

import it.jobtracker.Application;
import it.jobtracker.model.JobOffer;
import it.jobtracker.repository.JobRepository;
import it.jobtracker.source.JobSource;

import java.io.IOException;
import java.time.Clock;
import java.time.LocalDate;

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
    public void onReady(ApplicationReadyEvent event) throws IOException {
        if (event.getApplicationContext().getEnvironment().matchesProfiles("batch")) {
            refresh();
        } else {
            scheduledRefresh();
        }
    }

    @Scheduled(cron = "${jobs.cron}", zone = Application.ZONE)
    public void scheduledRefresh() {
        try {
            refresh();
        } catch (IOException e) {
            log.error("Importazione fallita, nuovo tentativo alla prossima esecuzione", e);
        }
    }

    public synchronized void refresh() throws IOException {
        var now = clock.instant();
        var today = LocalDate.ofInstant(now, clock.getZone());
        var offers = source.fetchJobs(today);
        int inserted = 0;
        for (var job : offers) {
            if (!today.equals(job.publishedOn())) continue;
            if (repository.saveIfAbsent(job, now)) inserted++;
        }
        log.info("Offerte | lette {} | nuove {} | data {}", offers.size(), inserted, today);
    }
}
