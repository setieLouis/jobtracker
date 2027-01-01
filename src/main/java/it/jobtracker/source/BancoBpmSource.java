package it.jobtracker.source;

import java.net.URI;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

@Component
@Profile("!mock")
class BancoBpmSource extends InterviewebSource {
    BancoBpmSource(@Value("${bancobpm.base-url:https://gruppobancobpm.intervieweb.it}") URI base,
                @Value("${bancobpm.delay-ms:1000}") long delay) {
        super("BANCO_BPM", "bancobpm", base, delay);
    }
}
