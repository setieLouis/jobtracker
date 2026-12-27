package it.jobtracker.source;

import it.jobtracker.model.JobOffer;

import java.io.IOException;
import java.time.LocalDate;
import java.util.List;

public interface JobSource {
    List<JobOffer> fetchJobs(LocalDate today) throws IOException;
}
