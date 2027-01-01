package it.jobtracker.source;

import java.net.URI;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

@Component
@Profile("!mock")
class FinecoSource extends InterviewebSource {
    FinecoSource(@Value("${fineco.base-url:https://finecobank.intervieweb.it}") URI base,
                @Value("${fineco.delay-ms:1000}") long delay) {
        super("FINECO", "fineco", base, delay);
    }
}
