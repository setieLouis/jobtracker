package it.jobtracker.repository;

import it.jobtracker.model.JobOffer;

import java.time.Instant;

public interface JobRepository {
    /** Restituisce true solo al primo inserimento, senza aggiornare i duplicati. */
    boolean saveIfAbsent(JobOffer offer, Instant firstSeen);

    /** Elimina le offerte rilevate per la prima volta entro la soglia inclusa. */
    void deleteSeenOnOrBefore(Instant cutoff);
}
