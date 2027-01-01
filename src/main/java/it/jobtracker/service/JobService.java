package it.jobtracker.service;

import it.jobtracker.Application;
import it.jobtracker.kairo.KairoDelivery;
import it.jobtracker.kairo.KairoClient;
import java.util.ArrayList;
import java.util.List;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.lang.Nullable;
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
    private final List<JobSource> sources;
    private final JobRepository repository;
    private final Clock clock;

    private final KairoDelivery kairo;

    JobService(JobSource source, JobRepository repository, Clock clock) {
        this(source, repository, clock, null);
    }

    JobService(JobSource source, JobRepository repository, Clock clock, KairoDelivery kairo) {
        this(List.of(source), repository, clock, kairo);
    }

    @Autowired
    JobService(List<JobSource> sources, JobRepository repository, Clock clock, @Nullable KairoDelivery kairo) {
        this.kairo = kairo;
        this.sources = sources;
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
        IOException failure = null;
        if (kairo != null) {
            try {
                kairo.recover();
            } catch (IOException e) {
                if (Thread.currentThread().isInterrupted()) throw e;
                failure = e;
                log.warn("Kairo | recupero incompleto: {}", e.getMessage());
            }
        }
        for (var source : sources) {
            try {
                scan(source);
            } catch (IOException e) {
                if (Thread.currentThread().isInterrupted()) throw e;
                log.error("[{}] Scansione fallita", source.name(), e);
                if (failure == null) failure = e;
                else failure.addSuppressed(e);
            }
        }
        if (failure != null) throw failure;
    }

    private void scan(JobSource source) throws IOException {
        log.info("[{}] Inizio scansione", source.name());
        var start = clock.instant().atZone(clock.getZone());
        var today = start.toLocalDate();
        var stats = new ScanStats();
        var inserted = new ArrayList<String>();
        KairoClient.Status status = null;
        int errors = 0;
        try {
            var offers = source.fetchJobs(today, stats);
            for (var job : offers) {
                if (job.publishedOn() == null ? !source.acceptsUndated() : !today.equals(job.publishedOn())) continue;
                if (repository.saveIfAbsent(job, start.toInstant())) inserted.add(job.id());
            }
            if (kairo != null) status = kairo.complete(source.name(), inserted, clock.instant());
            if (status != null && status.hasIssues()) throw new IOException("Esito Kairo da verificare");
        } catch (IOException | RuntimeException e) {
            errors++;
            throw e;
        } finally {
            var time = DateTimeFormatter.ofPattern("HH:mm:ss");
            var end = clock.instant().atZone(clock.getZone());
            var elapsed = Duration.between(start, end);
            var duration = "%02d:%02d:%02d".formatted(
                    elapsed.toHours(), elapsed.toMinutesPart(), elapsed.toSecondsPart());
            String extra = kairo == null ? "" : """
                    ╠══════════════════════════╬═════════════╣
                    ║ Kairo API                ║ %11s ║
                    ║ Offerte comunicate       ║ %11s ║
                    ║ Stato scansione          ║ %11.11s ║
                    ║ Notifiche inviate        ║ %11s ║
                    ║ Notifiche fallite        ║ %11s ║
                    ║ Offerte mancanti         ║ %11s ║
                    """.formatted(status == null ? "N/D" : "OK", status == null ? "-" : inserted.size(),
                    status == null ? "-" : status.status(), status == null ? "-" : status.sent(),
                    status == null ? "-" : status.failed(), status == null ? "-" : status.missingOfferIds().size());
            log.info("""
                    [%s] Fine scansione | analizzati %d | nuovi %d | errori %d
                    ╔════════════════════════════════════════╗
                    ║         RIEPILOGO IMPORTAZIONE         ║
                    ║ Azienda: %-29s ║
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
                    %s╚══════════════════════════╩═════════════╝""".formatted(
                    source.name(), stats.analyzed(), inserted.size(), errors, source.name().replace('_', ' '),
                    today.format(DateTimeFormatter.ofPattern("dd/MM/yyyy")), start.format(time), end.format(time),
                    duration, stats.pages(), stats.analyzed(), stats.accepted(), stats.rejected(),
                    stats.warnings(), errors, inserted.size(), extra));
        }
    }
}
