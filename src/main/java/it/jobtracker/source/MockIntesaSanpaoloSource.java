package it.jobtracker.source;

import it.jobtracker.model.JobOffer;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

@Component
@org.springframework.context.annotation.Profile("!intesa & !unicredit")
class MockIntesaSanpaoloSource implements JobSource {
    private record Sample(String id, String title, String city, int daysAgo) {}

    @Override
    public List<JobOffer> fetchJobs(LocalDate today) throws IOException {
        var resource = new ClassPathResource("mock/intesa-jobs.json");
        try (var input = resource.getInputStream()) {
            var samples = new ObjectMapper().readValue(input, Sample[].class);
            return Arrays.stream(samples).map(sample -> {
                var date = today.minusDays(sample.daysAgo());
                return new JobOffer("intesa-" + date + "-" + sample.id(),
                        sample.title(), sample.city(), date);
            }).toList();
        }
    }
}
