package it.jobtracker.model;

import java.time.LocalDate;

public record JobOffer(String id, String title, String city, LocalDate publishedOn, String url) {
    public JobOffer(String id, String title, String city, LocalDate publishedOn) {
        this(id, title, city, publishedOn, null);
    }
}
