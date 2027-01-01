package it.jobtracker.source;

import java.net.URI;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

@Component
@Profile("!mock")
class BperSource extends OracleSource {
    BperSource(@Value("${bper.base-url:https://fa-ewnv-saasfaprod1.fa.ocs.oraclecloud.com}") URI base,
               @Value("${bper.delay-ms:1000}") long delay) {
        super("BPER", base, "CX_1001", "BPER-Lavora-Con-Noi", delay);
    }
}
