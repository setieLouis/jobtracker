# JobTracker

Con Java 21 e Maven 3.9, dalla cartella del progetto esegui `mvn test` per i test e `mvn spring-boot:run` per l'avvio.

Il servizio importa subito le offerte simulate di Intesa e ripete la lettura alle 08, 13 e 19 (Europe/Rome). Per una sola esecuzione programmata alle 08 usa:

```bash
JOBS_CRON='0 0 8 * * *' mvn spring-boot:run
```

Per provare la deduplicazione imposta `JOBS_CRON='*/10 * * * * *'`. Nei log vedrai due offerte nuove all'avvio e zero nelle successive letture della stessa giornata.

Il file `src/main/resources/mock/intesa-jobs.json` contiene dati inventati. Il campo `daysAgo` vale 0 per oggi e 1 per ieri. La data fa parte dell'identificativo simulato per generare nuove offerte ogni giorno.

H2 conserva i dati in memoria fino allo spegnimento. Ogni minuto il servizio elimina le offerte inserite da almeno 24 ore. Le letture ripetute non prolungano la durata.

## Portale Intesa Sanpaolo

Il profilo predefinito usa i dati simulati. Per interrogare il portale pubblico con Java 21 esegui:

```bash
mvn package
java -jar target/jobtracker-0.1.0.jar --spring.profiles.active=intesa
```

La sorgente legge le pagine in ordine di data decrescente e apre le singole schede per verificare la data. Si ferma dopo una pagina interamente precedente a oggi oppure alla fine dei risultati. L'intervallo tra richieste è di un secondo (`intesa.delay-ms`). La località rimane vuota quando manca nella riga. I log segnalano eventuali schede saltate. Se il portale è irraggiungibile il servizio riprova al prossimo orario programmato.

I test HTTP usano un server locale con HTML simulato. Per verificare l'accesso al portale controlla i log dell'importazione con il profilo intesa.
