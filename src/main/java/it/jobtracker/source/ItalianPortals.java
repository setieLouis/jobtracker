package it.jobtracker.source;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import java.net.URI;

@Configuration(proxyBeanMethods = false)
@Profile("!mock")
class ItalianPortals {
    @Value("${jobs.portal-delay-ms:1000}") long delay;

    @Bean JobSource ing() {
        return new TalentBrewSource("ING", "https://careers.ing.com/en/location/italy-jobs/2618/3175395/2/1", delay);
    }

    @Bean JobSource barclays() {
        return new TalentBrewSource("BARCLAYS", "https://search.jobs.barclays/location/italy-jobs/13015/3175395/2", delay);
    }

    @Bean JobSource citi() {
        return new TalentBrewSource("CITI", "https://jobs.citi.com/location/italy-jobs/287/3175395/2", delay);
    }

    @Bean JobSource deutscheBank() {
        return new DeutscheBankSource("https://api-deutschebank.beesite.de/search/", delay);
    }

    @Bean JobSource credem() {
        return new OracleSource("CREDEM", URI.create("https://hczf.fa.em2.oraclecloud.com"), "CX_1", "CX_1", delay);
    }

    @Bean JobSource iccrea() {
        return new OracleSource("ICCREA", URI.create("https://fa-exnq-saasfaprod1.fa.ocs.oraclecloud.com"), "CX_1", "CX_1", delay);
    }

    @Bean JobSource cassaCentrale() {
        return new SapSource("CASSA_CENTRALE", "https://jobs.cassacentrale.it/search/?locale=it_IT", delay);
    }

    @Bean JobSource sparkasse() {
        return new SapSource("SPARKASSE", "https://jobs.sparkasse.it/search/?locale=it_IT", delay);
    }

    @Bean JobSource bnl() {
        return new BnlSource("https://www.bnpparibas.it/it/lavora-con-noi/offerte-di-lavoro/?entity%5B%5D=bnl", delay);
    }

    @Bean JobSource ifis() {
        return new IfisSource("https://posizioniaperte.bancaifis.it/?cngLanguage=ITA", delay);
    }

    @Bean JobSource mediobanca() {
        return new InterviewebFeedSource("MEDIOBANCA", "https://www.mediobanca.com/it/lavora-con-noi/posizioni-aperte.html", "mediobanca.intervieweb.it", delay);
    }

    @Bean JobSource piemonte() {
        return new PiemonteSource("https://www.bancadelpiemonte.it/chi-siamo/lavora-con-noi/", delay);
    }

    @Bean JobSource mediolanum() {
        return new MediolanumSource("https://mediolanum.csod.com/ats/careersite/search.aspx?site=5&c=mediolanum", delay);
    }

    @Bean JobSource aidexa() { return new AidexaSource("https://aidexa.factorial.it/", delay); }

    @Bean JobSource cherry() {
        return new CherrySource("https://www.cherrybank.it/lavora-con-noi/posizioni-aperte/", delay);
    }

    @Bean JobSource profilo() { return new ProfiloSource("https://www.bancaprofilo.it/lavora-con-noi/", delay); }
}
