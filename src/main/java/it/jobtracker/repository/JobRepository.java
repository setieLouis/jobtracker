package it.jobtracker.repository;

import it.jobtracker.model.JobOffer;

import java.time.Instant;

public interface JobRepository {
    /** Restituisce true solo al primo inserimento, completando URL e RAL mancanti senza rinnovare la scadenza. */
    boolean saveIfAbsent(JobOffer offer, Instant firstSeen);
}
