package it.jobtracker.service;

import it.jobtracker.Application;
import it.jobtracker.model.JobOffer;
import it.jobtracker.repository.JobRepository;
import it.jobtracker.source.JobSource;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import org.junit.jupiter.api.Test;

import static org.mockito.Mockito.*;

class JobServiceUnitTest {
    private final Instant now = Instant.parse("2026-01-01T23:30:00Z");
    private final Clock clock = Clock.fixed(now, ZoneId.of(Application.ZONE));
    private final JobRepository repository = mock(JobRepository.class);

    @Test
    void savesOnlyTodaysOffers() {
        var today = LocalDate.of(2026, 1, 2);
        var current = new JobOffer("1", "Java", "Roma", today);
        JobSource source = date -> List.of(current,
                new JobOffer("2", "Java", "Milano", today.minusDays(1)),
                new JobOffer("3", "Java", "Torino", today.plusDays(1)));

        new JobService(source, repository, clock).refresh();

        verify(repository, only()).saveIfAbsent(current, now);
    }

    @Test
    void delegatesCleanupWithInclusiveCutoff() {
        new JobService(date -> List.of(), repository, clock).cleanup();

        verify(repository, only()).deleteSeenOnOrBefore(now.minus(Duration.ofHours(24)));
    }
}
