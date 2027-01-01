package it.jobtracker.source;

import it.jobtracker.model.JobOffer;

import java.io.IOException;
import java.time.LocalDate;
import java.util.List;

public interface JobSource {
    default String name() { return "INTESA"; }
    default boolean acceptsUndated() { return false; }

    List<JobOffer> fetchJobs(LocalDate today) throws IOException;

    default List<JobOffer> fetchJobs(LocalDate today, ScanStats stats) throws IOException {
        var offers = fetchJobs(today);
        for (var offer : offers) stats.classified(today.equals(offer.publishedOn()));
        return offers;
    }
}
