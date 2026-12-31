package it.jobtracker.model;

import java.time.LocalDate;

public record JobOffer(String id, String title, String city, LocalDate publishedOn, String url, String ral,
                       String company) {
    public JobOffer(String id, String title, String city, LocalDate publishedOn, String url, String ral) {
        this(id, title, city, publishedOn, url, ral, "INTESA");
    }

    public JobOffer(String id, String title, String city, LocalDate publishedOn, String url) {
        this(id, title, city, publishedOn, url, null);
    }

    public JobOffer(String id, String title, String city, LocalDate publishedOn) {
        this(id, title, city, publishedOn, null);
    }
}
