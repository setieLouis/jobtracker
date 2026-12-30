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
        try {
            mongo.insert(JobDocument.from(offer, firstSeen));
            return true;
        } catch (DuplicateKeyException duplicate) {
            if (offer.url() != null && !offer.url().isBlank()) {
                var missingUrl = Criteria.where("_id").is(offer.id()).and("url").is(null);
                mongo.updateFirst(Query.query(missingUrl), Update.update("url", offer.url()), JobDocument.class);
            }
            if (offer.ral() != null && !offer.ral().isBlank()) {
                var missingRal = Criteria.where("_id").is(offer.id()).and("ral").is(null);
                mongo.updateFirst(Query.query(missingRal), Update.update("ral", offer.ral()), JobDocument.class);
            }
            return false;
        }
    }
}
