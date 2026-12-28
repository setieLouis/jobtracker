package it.jobtracker.service;

import it.jobtracker.Application;
import it.jobtracker.model.JobOffer;
import it.jobtracker.repository.JobRepository;
import it.jobtracker.source.JobSource;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import static org.assertj.core.api.Assertions.*;

import static org.mockito.Mockito.*;

@ExtendWith(OutputCaptureExtension.class)
class JobServiceUnitTest {
    private final Instant now = Instant.parse("2026-01-01T23:30:00Z");
    private final Clock clock = Clock.fixed(now, ZoneId.of(Application.ZONE));
    private final JobRepository repository = mock(JobRepository.class);

    @Test
    void savesOnlyTodaysOffers(CapturedOutput output) throws java.io.IOException {
        var today = LocalDate.of(2026, 1, 2);
        var current = new JobOffer("1", "Java", "Roma", today);
        JobSource source = date -> List.of(current,
                new JobOffer("2", "Java", "Milano", today.minusDays(1)),
                new JobOffer("3", "Java", "Torino", today.plusDays(1)));

        new JobService(source, repository, clock).refresh();

        var report = output.getAll().substring(output.getAll().indexOf("╔")).strip();
        assertThat(report.lines().toList()).hasSize(19).allSatisfy(line -> assertThat(line).hasSize(42));
        assertThat(report.replaceAll("\s+", " ")).containsSubsequence(
                "RIEPILOGO IMPORTAZIONE", "Data ║ 02/01/2026", "Inizio ║ 00:30:00", "Fine ║ 00:30:00",
                "Durata ║ 00:00:00", "Pagine analizzate ║ 0", "Annunci analizzati ║ 3",
                "Accettati ║ 1", "Scartati ║ 2", "Warning ║ 0", "Errori ║ 0", "Nuovi inserimenti ║ 0");
        verify(repository, only()).saveIfAbsent(current, now);
    }

    @Test
    void alignsCountsAndMeasuresDuration(CapturedOutput output) throws java.io.IOException {
        var timer = mock(Clock.class);
        when(timer.getZone()).thenReturn(clock.getZone());
        when(timer.instant()).thenReturn(now, now.plusSeconds(76));
        JobSource source = date -> java.util.Collections.nCopies(50,
                new JobOffer("1", "Java", "Roma", date.minusDays(1)));
        new JobService(source, repository, timer).refresh();
        assertThat(output.getAll()).contains("║ Durata                   ║ 00:01:16    ║",
                "║ Annunci analizzati       ║          50 ║");
    }

    @Test
    void reportsFailureAndPropagatesIt(CapturedOutput output) {
        JobSource source = date -> { throw new java.io.IOException("offline"); };
        assertThatThrownBy(() -> new JobService(source, repository, clock).refresh())
                .isInstanceOf(java.io.IOException.class);
        assertThat(output.getAll().replaceAll("\s+", " ")).contains("Errori ║ 1", "Nuovi inserimenti ║ 0");
    }
}
