package it.jobtracker.repository.mongo;

import it.jobtracker.model.JobOffer;
import java.time.Instant;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;
import org.springframework.data.mongodb.core.mapping.MongoId;
import org.springframework.data.mongodb.core.mapping.Field;

@Document("job_offers")
record JobDocument(
        @MongoId String id,
        String title,
        String city,
        String publishedOn,
        String url,
        String company,
        @Field(write = Field.Write.ALWAYS) String ral,
        @Indexed(expireAfter = "24h") Instant createdAt) {

    static JobDocument from(JobOffer offer, Instant firstSeen) {
        return new JobDocument(offer.id(), offer.title(), offer.city(),
                offer.publishedOn() == null ? null : offer.publishedOn().toString(), offer.url(), offer.company(), offer.ral(), firstSeen);
    }
}
