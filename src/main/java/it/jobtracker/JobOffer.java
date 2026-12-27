package it.jobtracker;

import java.time.LocalDate;

public record JobOffer(String id, String title, String city, LocalDate publishedOn) {}
