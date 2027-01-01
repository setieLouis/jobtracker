package it.jobtracker.repository.mongo;

import it.jobtracker.model.JobOffer;
import it.jobtracker.repository.JobRepository;
import java.time.Instant;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.data.mongodb.core.MongoOperations;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Repository;

@Repository
class MongoJobRepository implements JobRepository {
    private final MongoOperations mongo;

    MongoJobRepository(MongoOperations mongo) {
        this.mongo = mongo;
    }

    @Override
    public boolean saveIfAbsent(JobOffer offer, Instant firstSeen) {
        if (offer.publishedOn() != null) return insert(offer, firstSeen);
        // Gli ID senza data devono sopravvivere al TTL di job_offers.
        var seen = Query.query(Criteria.where("_id").is(offer.id()));
        if (mongo.exists(seen, "undated_jobs_seen")) return false;
        boolean inserted = insert(offer, firstSeen);
        mongo.upsert(seen, new Update().setOnInsert("firstSeen", firstSeen), "undated_jobs_seen");
        return inserted;
    }

    private boolean insert(JobOffer offer, Instant firstSeen) {
        try {
            mongo.insert(JobDocument.from(offer, firstSeen));
            return true;
        } catch (DuplicateKeyException duplicate) {
            fillMissing(offer.id(), "url", offer.url());
            fillMissing(offer.id(), "ral", offer.ral());
            fillMissing(offer.id(), "company", offer.company());
            return false;
        }
    }

    private void fillMissing(String id, String field, String value) {
        if (value == null || value.isBlank()) return;
        var missing = Criteria.where("_id").is(id).and(field).is(null);
        mongo.updateFirst(Query.query(missing), Update.update(field, value), JobDocument.class);
    }
}
