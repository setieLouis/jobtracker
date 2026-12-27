package it.jobtracker.repository;

import it.jobtracker.model.JobOffer;

import java.time.Instant;

public interface JobRepository {
    /** Restituisce true solo al primo inserimento, senza aggiornare i duplicati. */
    boolean saveIfAbsent(JobOffer offer, Instant firstSeen);
}
