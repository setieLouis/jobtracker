package it.jobtracker.kairo;

import java.io.IOException;
import java.time.Instant;
import java.util.List;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Profile;
import org.springframework.data.mongodb.core.MongoOperations;
import org.springframework.data.mongodb.core.query.*;
import org.springframework.stereotype.Service;

@Service
@Profile("kairo & !local & !mock")
public class KairoDelivery {
    private static final String COLLECTION = "kairo_pending";
    private static final org.slf4j.Logger log = LoggerFactory.getLogger(KairoDelivery.class);
    private final MongoOperations mongo;
    private final KairoClient client;

    @Autowired
    public KairoDelivery(MongoOperations mongo) throws IOException {
        this(mongo, KairoClient.configured());
    }

    KairoDelivery(MongoOperations mongo, KairoClient client) {
        this.mongo = mongo;
        this.client = client;
    }

    record Pending(@org.springframework.data.annotation.Id String id, KairoClient.Scan scan, boolean submitted) {}

    public KairoClient.Status complete(String source, List<String> ids, Instant end) throws IOException {
        var scan = KairoClient.Scan.create(source, ids, end);
        var pending = mongo.insert(new Pending(scan.scanId(), scan, false), COLLECTION);
        return deliver(pending);
    }

    public void recover() throws IOException {
        IOException failure = null;
        for (var pending : mongo.findAll(Pending.class, COLLECTION)) {
            try {
                if (deliver(pending).hasIssues()) failure = new IOException("Esito Kairo da verificare per " + pending.scan().source() + " " + pending.id());
            } catch (IOException e) {
                if (Thread.currentThread().isInterrupted()) throw e;
                failure = new IOException("[" + pending.scan().source() + "] " + e.getMessage(), e);
                break; // Evita ulteriori attese durante un disservizio.
            }
        }
        if (failure != null) throw failure;
    }

    private KairoClient.Status deliver(Pending item) throws IOException {
        var query = Query.query(Criteria.where("_id").is(item.id()));
        log.info("[{}] Kairo | scanId {} | nuove {}", item.scan().source(), item.id(), item.scan().newOffers());
        if (!item.submitted()) {
            client.submit(item.scan());
            mongo.updateFirst(query, Update.update("submitted", true), COLLECTION);
        }
        var status = client.lookup(item.id(), item.scan().source());
        log.info("[{}] Kairo | {} | inviate {} | fallite {} | offerte mancanti {}", item.scan().source(), status.status(),
                status.sent(), status.failed(), status.missingOfferIds().size());
        if ("COMPLETED".equals(status.status()) && status.failed() == 0 && status.missingOfferIds().isEmpty()) {
            mongo.remove(query, COLLECTION);
        } else if (status.hasIssues()) {
            mongo.updateFirst(query, Update.update("lastStatus", status.status()), COLLECTION);
        }
        return status;
    }
}
