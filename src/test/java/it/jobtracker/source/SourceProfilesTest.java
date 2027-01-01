package it.jobtracker.source;

import it.jobtracker.kairo.KairoDelivery;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import static org.assertj.core.api.Assertions.assertThat;

class SourceProfilesTest {
    @Test
    void discoversAllBanksByDefaultAndInProduction() {
        check(false, false);
        check(false, true, "batch", "kairo");
        check(false, false, "local", "batch", "kairo");
    }

    @Test
    void mockIsIsolatedFromRealSourcesAndKairo() {
        check(true, false, "mock", "batch", "kairo");
        check(true, false, "local", "batch", "mock");
    }

    private void check(boolean mock, boolean kairo, String... profiles) {
        try (var context = new AnnotationConfigApplicationContext()) {
            context.getEnvironment().setActiveProfiles(profiles);
            context.scan("it.jobtracker.source");
            context.register(KairoDelivery.class);
            // Verifica il profilo senza caricare credenziali o connettersi ad Atlas.
            assertThat(context.containsBeanDefinition("kairoDelivery")).isEqualTo(kairo);
            if (kairo) context.removeBeanDefinition("kairoDelivery");
            context.refresh();
            var sources = context.getBeansOfType(JobSource.class).values();
            if (mock) {
                assertThat(sources).singleElement().isInstanceOf(MockIntesaSanpaoloSource.class);
            } else {
                assertThat(sources).extracting(JobSource::name).containsExactlyInAnyOrder("INTESA", "UNICREDIT", "BPER", "FINECO", "BANCO_BPM",
                        "CREDEM", "ICCREA", "CASSA_CENTRALE", "SPARKASSE", "BNL", "BANCA_IFIS", "MEDIOBANCA",
                        "BANCA_PIEMONTE", "MEDIOLANUM", "AIDEXA", "CHERRY_BANK", "BANCA_PROFILO",
                        "DEUTSCHE_BANK", "CITI", "ING", "BARCLAYS");
            }
        }
    }
}
