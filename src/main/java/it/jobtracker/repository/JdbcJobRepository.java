package it.jobtracker.repository;

import it.jobtracker.model.JobOffer;

import java.time.Instant;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
class JdbcJobRepository implements JobRepository {
    private final JdbcTemplate db;

    JdbcJobRepository(JdbcTemplate db) {
        this.db = db;
    }

    @Override
    public boolean saveIfAbsent(JobOffer offer, Instant firstSeen) {
        return db.update("""
                INSERT INTO offers (external_id, title, city, published_on, first_seen)
                SELECT ?, ?, ?, ?, ?
                WHERE NOT EXISTS (SELECT 1 FROM offers WHERE external_id = ?)
                """, offer.id(), offer.title(), offer.city(), offer.publishedOn(), firstSeen, offer.id()) == 1;
    }

    @Override
    public void deleteSeenOnOrBefore(Instant cutoff) {
        db.update("DELETE FROM offers WHERE first_seen <= ?", cutoff);
    }
}
