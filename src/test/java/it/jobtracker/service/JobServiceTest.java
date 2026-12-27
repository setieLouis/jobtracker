package it.jobtracker.service;

import it.jobtracker.Application;
import it.jobtracker.repository.JobRepository;
import it.jobtracker.source.JobSource;

import java.io.IOException;
import java.time.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(properties = "jobs.cron=-")
@Transactional
class JobServiceTest {
    @Autowired JdbcTemplate db;
    @Autowired JobSource source;
    @Autowired JobRepository repository;

    private JobService at(String instant) {
        return new JobService(source, repository, Clock.fixed(Instant.parse(instant), ZoneId.of(Application.ZONE)));
    }

    @Test
    void importsOnlyItalianTodayAndIgnoresDuplicates() throws IOException {
        db.update("DELETE FROM offers");
        var service = at("2026-01-01T23:30:00Z");
        service.refresh();
        service.refresh();
        assertThat(db.queryForList("SELECT external_id FROM offers", String.class))
                .containsExactlyInAnyOrder("intesa-2026-01-02-001", "intesa-2026-01-02-002");
    }

    @Test
    void expiresAfter24HoursFromFirstImport() throws IOException {
        db.update("DELETE FROM offers");
        at("2026-05-01T06:00:00Z").refresh();
        at("2026-05-01T11:00:00Z").refresh();
        at("2026-05-02T05:59:59Z").cleanup();
        assertThat(db.queryForObject("SELECT COUNT(*) FROM offers", Integer.class)).isEqualTo(2);
        at("2026-05-02T06:00:00Z").cleanup();
        assertThat(db.queryForObject("SELECT COUNT(*) FROM offers", Integer.class)).isZero();
    }
}
