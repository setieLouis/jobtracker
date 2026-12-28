package it.jobtracker.service;

import it.jobtracker.Application;
import it.jobtracker.source.ScanStats;
import it.jobtracker.repository.JobRepository;
import it.jobtracker.source.JobSource;

import java.io.IOException;
import java.time.Clock;
import java.time.Duration;
import java.time.format.DateTimeFormatter;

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
        var start = clock.instant().atZone(clock.getZone());
        var today = start.toLocalDate();
        var stats = new ScanStats();
        int inserted = 0;
        int errors = 0;
        try {
            var offers = source.fetchJobs(today, stats);
            for (var job : offers) {
                if (!today.equals(job.publishedOn())) continue;
                if (repository.saveIfAbsent(job, start.toInstant())) inserted++;
            }
        } catch (IOException | RuntimeException e) {
            errors++;
            throw e;
        } finally {
            var time = DateTimeFormatter.ofPattern("HH:mm:ss");
            var end = clock.instant().atZone(clock.getZone());
            var elapsed = Duration.between(start, end);
            var duration = "%02d:%02d:%02d".formatted(
                    elapsed.toHours(), elapsed.toMinutesPart(), elapsed.toSecondsPart());
            log.info("""

                    ╔════════════════════════════════════════╗
                    ║         RIEPILOGO IMPORTAZIONE         ║
                    ╠══════════════════════════╦═════════════╣
                    ║ Metrica                  ║ Risultato   ║
                    ╠══════════════════════════╬═════════════╣
                    ║ Data                     ║ %-11s ║
                    ║ Inizio                   ║ %-11s ║
                    ║ Fine                     ║ %-11s ║
                    ║ Durata                   ║ %-11s ║
                    ╠══════════════════════════╬═════════════╣
                    ║ Pagine analizzate        ║ %11d ║
                    ║ Annunci analizzati       ║ %11d ║
                    ║ Accettati                ║ %11d ║
                    ║ Scartati                 ║ %11d ║
                    ╠══════════════════════════╬═════════════╣
                    ║ Warning                  ║ %11d ║
                    ║ Errori                   ║ %11d ║
                    ║ Nuovi inserimenti        ║ %11d ║
                    ╚══════════════════════════╩═════════════╝""".formatted(
                    today.format(DateTimeFormatter.ofPattern("dd/MM/yyyy")), start.format(time), end.format(time),
                    duration, stats.pages(), stats.analyzed(), stats.accepted(), stats.rejected(),
                    stats.warnings(), errors, inserted));
        }
    }
}
