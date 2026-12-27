package it.jobtracker.repository.mongo;

import it.jobtracker.model.JobOffer;
import it.jobtracker.repository.JobRepository;
import java.time.Instant;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.data.mongodb.core.MongoOperations;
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
            return false;
        }
    }
}
