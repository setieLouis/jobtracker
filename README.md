# JobTracker

Con Java 21 e Maven 3.9, dalla cartella del progetto esegui `mvn test` per i test e `mvn spring-boot:run` per l'avvio.

Senza profili il servizio importa subito le offerte reali delle 17 sorgenti (Intesa, UniCredit, BPER, Fineco, Banco BPM e le [12 nuove sorgenti](FONTI_BANCHE.md)) e ripete la lettura alle 08, 13 e 19 (Europe/Rome). Per una sola esecuzione programmata alle 08 usa:

```bash
JOBS_CRON='0 0 8 * * *' mvn spring-boot:run
```

Per provare la deduplicazione con dati simulati esegui `JOBS_CRON='*/10 * * * * *' mvn spring-boot:run -Dspring-boot.run.profiles=local,mock`. Nei log vedrai due offerte nuove all'avvio e zero nelle successive letture della stessa giornata.

Il file `src/main/resources/mock/intesa-jobs.json` contiene dati inventati. Il campo `daysAgo` vale 0 per oggi e 1 per ieri. La data fa parte dell'identificativo simulato per generare nuove offerte ogni giorno.

## MongoDB locale

Su macOS verifica con `podman machine list` che la macchina sia avviata. Se la lista è vuota esegui `podman machine init`, poi `podman machine start`. Se la macchina è già attiva salta questi passaggi.

Crea il container una sola volta con Podman, senza richiedere Compose:

```bash
podman run -d --name jobtracker-mongo \
  -p 127.0.0.1:27018:27017 \
  -v jobtracker_mongo-data:/data/db \
  docker.io/library/mongo:8.0
```

Agli avvii successivi usa `podman start jobtracker-mongo` se il container è fermo. Verifica che il ping restituisca `ok: 1`, poi avvia il progetto con Java 21 e Maven dalla radice di JobTracker.

```bash
podman exec jobtracker-mongo mongosh --quiet --eval 'db.adminCommand({ping: 1})'
mvn spring-boot:run -Dspring-boot.run.profiles=local
```

Il profilo `local` usa `mongodb://127.0.0.1:27018/jobtracker_local` anche se hai configurato `MONGODB_URI` per Atlas. MongoDB ascolta solo in locale e non richiede credenziali. Il volume conserva i dati tra gli avvii. Se hai MongoDB nativo sulla stessa porta puoi saltare i passaggi Podman.

Per eseguire una sola importazione da entrambe le banche sul database locale:

```bash
mvn spring-boot:run -Dspring-boot.run.profiles=local,batch
```

Per una singola prova con dati simulati usa `local,batch,mock`. Per leggere gli annunci e fermare MongoDB:

```bash
podman exec jobtracker-mongo mongosh jobtracker_local --quiet --eval 'db.job_offers.find().toArray()'
podman stop jobtracker-mongo
```

## MongoDB senza profilo local

Per avviare il servizio serve MongoDB. Il valore predefinito è `mongodb://localhost:27017/jobtracker`. Per Atlas puoi creare il file locale `atlas-credentials.env` nella directory di avvio, accanto a `pom.xml`. Inserisci una riga `MONGODB_URI="mongodb+srv://..."` con la URI completa. Il file è escluso da Git. Se è presente la variabile di ambiente `MONGODB_URI`, ha la precedenza e il file viene ignorato.

In alternativa imposta `MONGODB_URI` con la stringa di connessione del cluster. In Bash puoi inserirla senza mostrarla a schermo o salvarla nella cronologia.

```bash
read -rs -p "URI MongoDB Atlas: " MONGODB_URI
export MONGODB_URI
mvn spring-boot:run
```

Il database è `jobtracker`. L'utente deve poter scrivere nella collection `job_offers` e creare indici. Il profilo `mock` salva le offerte simulate nel database configurato. Per tenere separati i dati simulati da quelli reali usa un'istanza locale per le prove.

La chiave `_id` identifica l'offerta. Per gli annunci reali, `url` contiene il link diretto alla scheda della banca. Se manca, viene aggiunto quando l'offerta viene nuovamente importata, senza modificare `createdAt`. La data di pubblicazione è una stringa ISO in `publishedOn`. L'indice TTL sul campo BSON Date `createdAt` scade dopo 86.400 secondi dalla prima rilevazione. I duplicati non rinnovano la scadenza. MongoDB elimina i documenti in background, quindi possono restare visibili per qualche tempo dopo la scadenza.

I test Maven usano un server MongoDB simulato in memoria e non richiedono Atlas.

## Portale Intesa Sanpaolo

Per interrogare entrambi i portali pubblici con Java 21 esegui:

```bash
mvn package
java -jar target/jobtracker-0.1.0.jar --spring.profiles.active=batch
```

La sorgente Intesa limita la ricerca alle offerte in Italia con il filtro del portale `optionsFacetsDD_country=IT` su ogni pagina. La sorgente legge le pagine in ordine di data decrescente e apre le singole schede per verificare la data. Si ferma alla prima scheda con data precedente a oggi oppure alla fine dei risultati. Se la data manca o non è leggibile, registra un avviso e prosegue. Se il portale restituisce risultati fuori ordine, eventuali offerte di oggi successive alla prima scheda più vecchia possono sfuggire. L'intervallo tra richieste è di un secondo (`intesa.delay-ms`). La località rimane vuota quando manca nella riga. I log segnalano eventuali schede saltate. Se il portale è irraggiungibile il servizio riprova al prossimo orario programmato.

I test HTTP usano un server locale con HTML simulato. Per verificare l'accesso al portale controlla i log dell'importazione relative a Intesa.

## GitHub Actions

Il workflow JobTracker esegue build e test su push e pull request. Solo le esecuzioni manuali e programmate avviano anche l'importazione reale. Il profilo `batch` disabilita il cron interno, esegue una sola importazione e chiude Spring. Spring rileva tutte le implementazioni di `JobSource` attive. Le sorgenti reali usano `@Profile("!mock")`.

1. In Settings → Environments → mongo → Environment secrets crea il secret `MONGODB_URI`. Copia solo la URI completa, senza virgolette o prefisso.
2. Crea un service account Atlas dedicato al progetto con ruolo Project Network Access Manager. Aggiungi nello stesso environment i secret ATLAS_PROJECT_ID (ID progetto di 24 cifre esadecimali), ATLAS_CLIENT_ID e ATLAS_CLIENT_SECRET. Se l'organizzazione richiede una lista IP anche per le API amministrative, serve un runner con uscita già autorizzata. Limita l'environment al branch predefinito e proteggi le modifiche al workflow.
3. Pubblica il workflow sul branch predefinito. In Actions → JobTracker → Run workflow seleziona quel branch e verifica i log. L'esecuzione scrive su Atlas.

### Pianificazione delle importazioni

Quattro avvii giornalieri alle 08:00, 12:00, 16:00 e 20:00 nel fuso `Europe/Rome`. Le offerte pubblicate dopo l’ultima scansione possono sfuggire al filtro giornaliero. Il cron di Spring è indipendente.

Di default importa il cron di GitHub. La variabile **di repository** `JOBTRACKER_SCHEDULER=external` abilita le importazioni programmate esterne ed esclude quelle del cron GitHub. Gli avvii GitHub interni possono ancora apparire come saltati. La modalità manuale resta disponibile.

1. Pubblica il workflow aggiornato sul branch predefinito. In Actions verifica che Run workflow mostri il campo «Modalità di avvio». Prima della pubblicazione il vecchio workflow non dispone della modalità di prova.
2. Crea un token GitHub fine-grained limitato a `setieLouis/jobtracker` con permesso Actions in scrittura e scadenza. Chi possiede il token può anche avviare altri workflow del repository. Conservalo solo nella configurazione protetta dello scheduler.
3. In cron-job.org crea un job inizialmente disabilitato. Imposta il fuso `Europe/Rome` e la pianificazione personalizzata `0 8,12,16,20 * * *`. Metodo `POST`, URL e intestazioni seguenti.

```text
https://api.github.com/repos/setieLouis/jobtracker/actions/workflows/jobtracker.yml/dispatches

Authorization: Bearer <TOKEN_GITHUB>
Accept: application/vnd.github+json
Content-Type: application/json
```

4. Prova la richiesta con questo corpo JSON. Controlla in Actions che «JobTracker | Test collegamento» esegua solo `check-dispatch`. La risposta HTTP da sola non conferma il completamento del workflow.

```json
{"ref":"feature/mongodb","inputs":{"trigger":"test"}}
```

5. Dopo la prova, sostituisci il corpo con quello sotto. Tra due esecuzioni, imposta la variabile di repository `JOBTRACKER_SCHEDULER` a `external` e abilita il job esterno. Verifica che il primo run «JobTracker | Cron esterno» completi `import-jobs`. Per tornare al cron GitHub disabilita il job esterno e rimuovi la variabile.

```json
{"ref":"feature/mongodb","inputs":{"trigger":"external"}}
```

## Consegna a Kairo

Il workflow di importazione usa i profili `batch,kairo`. Configura i due secret `KAIRO_API_KEY` e `KAIRO_API_UR` nell’environment GitHub `mongo`. Il secondo contiene l’URL base HTTPS, senza il percorso `/api/v1`. Per compatibilità il workflow accetta anche `KAIRO_API_URL` come secret o variabile. Se manca uno dei due valori, lo step si ferma prima di avviare Java. Test e build non richiedono credenziali.

```bash
export KAIRO_API_UR=https://kairo-0gz0.onrender.com
read -rs -p "Chiave Kairo " KAIRO_API_KEY
export KAIRO_API_KEY
```

Per un batch reale da terminale, imposta la connessione allo stesso database Atlas letto da Kairo. Dalla radice del progetto il client legge `src/main/resources/kairo.env` se manca la variabile d’ambiente `KAIRO_API_KEY`. Il file accetta chiave e URL nel formato `NOME=valore`, anche tra virgolette. È escluso dal JAR e da Git. In produzione usa le variabili d’ambiente. Il timeout massimo per richiesta è configurabile con `KAIRO_TIMEOUT_SECONDS` (120 secondi di default).

Il comando seguente può inviare notifiche reali tramite Kairo.

```bash
mvn spring-boot:run -Dspring-boot.run.profiles=batch,kairo
```

Senza il profilo `kairo`, con il profilo `local` o con dati simulati il client resta disattivato. Per le prove usa `mvn test` oppure `local,batch`.

Il batch salva nella collection `kairo_pending` una scansione con gli ID appena inseriti, anche quando la lista è vuota. Servono permessi di lettura, inserimento, aggiornamento e cancellazione sulla collection. Il client chiama `POST /api/v1/scans/completed` e poi `GET /api/v1/scans/{scanId}`. Ritenta fino a tre volte in totale per errori di rete, HTTP 429 e 5xx. Il replay della POST presuppone che Kairo deduplichi per `scanId`.

All’avvio successivo con Kairo attivo, il batch riprende le richieste pendenti. Per quelle già accettate verifica solo lo stato. Rimuove dalla coda le scansioni completate senza errori o offerte mancanti. Per esiti negativi controlla lo scanId nei log e verifica il problema su Kairo. Gli inserimenti delle offerte e la registrazione in coda sono operazioni separate. Un arresto tra le due può richiedere il recupero manuale degli ID prima della scadenza delle offerte.

## UniCredit Italia

La sorgente UniCredit legge [UniCredit Careers](https://careers.unicredit.eu/it_IT/jobsuche). Per una prova locale con MongoDB, senza contattare Kairo, esegui dalla radice:

```bash
docker compose up -d
mvn spring-boot:run -Dspring-boot.run.profiles=local,batch
docker compose exec mongo mongosh jobtracker_local --quiet --eval 'db.job_offers.find({company:"UNICREDIT"}).toArray()'
```

Per tutte le banche usa `local,batch`. Ogni sorgente ha il proprio riepilogo. Un errore di lettura viene riportato al termine del batch dopo aver tentato anche le altre sorgenti.

Il portale italiano elenca più nazioni. Il parser segue i collegamenti «Avanti», apre soltanto le schede italiane e deduplica per ID. Le date non sono sempre in ordine decrescente, quindi esamina tutte le pagine anche quando trova annunci vecchi. Usa `datePosted` del JSON-LD JobPosting e conserva solo gli annunci di oggi in Europe/Rome. La pausa predefinita è di un secondo per richiesta (`unicredit.delay-ms`). La scansione completa può richiedere diversi minuti.

Gli ID hanno un prefisso per sorgente. Il campo `company` identifica la banca, anche quando il portale è condiviso. Le banche usano il campo `ral`. Per UniCredit viene salvato il testo originale del campo «Retribuzione». Se manca, il parser cerca una RAL esplicita nella scheda.

In produzione ogni sorgente invia a Kairo una scansione separata, anche con zero nuovi ID. Ogni importazione GitHub Actions esegue le scansioni delle sorgenti attive e può generare notifiche reali.

## BPER

La sorgente legge il [portale carriere BPER](https://fa-ewnv-saasfaprod1.fa.ocs.oraclecloud.com/hcmUI/CandidateExperience/it/sites/BPER-Lavora-Con-Noi/jobs)
tramite il catalogo pubblico Oracle HCM del sito `CX_1001`. Scorre le pagine e considera
gli annunci con sede principale italiana e data di pubblicazione odierna in Europe/Rome.
La candidatura rimane sul portale BPER. La RAL viene cercata nella descrizione breve.
Gli ID hanno la forma `bper-37`. La sorgente e il campo `company` valgono `BPER`.

Il batch standard rileva la sorgente automaticamente, anche quando non ci sono nuovi annunci.
Il profilo `mock` la esclude. Configurazioni facoltative: `bper.base-url` per l'origine HTTP
e `bper.delay-ms` per la pausa fra pagine (1000 ms). Per i test isolati esegui
`mvn -Dtest=BperSourceTest,SourceProfilesTest test`.

## Fineco e Banco BPM

Le due banche condividono il parser `InterviewebSource` e inviano scansioni separate a Kairo.
La sorgente `BANCO_BPM` legge il [portale del Gruppo Banco BPM](https://gruppobancobpm.intervieweb.it/it/career).
I suoi ID hanno prefisso `bancobpm-` e le impostazioni facoltative sono
`bancobpm.base-url` e `bancobpm.delay-ms` (1000 ms per scheda).

La sorgente `FINECO` legge il [portale carriere FinecoBank](https://finecobank.intervieweb.it/it/career)
nei profili reali. Analizza le schede italiane e conserva titolo, sede, link di candidatura
e RAL esplicita, quando presente. Gli ID sono del tipo `fineco-139250`.
Si possono configurare `fineco.base-url` e `fineco.delay-ms` (1000 ms per scheda).

Quando la scheda contiene una data di pubblicazione in formato JobPosting, si applica
il filtro giornaliero Europe/Rome. Altrimenti `publishedOn` rimane assente e la prima
scansione importa anche gli annunci già aperti. Il servizio deve poter leggere e scrivere
`undated_jobs_seen`, che conserva solo ID e istante della prima rilevazione senza TTL.
Così un ID privo di data non viene importato di nuovo dopo la scadenza di `job_offers`,
anche se la posizione viene riaperta con lo stesso ID.

Entrambi i portali verificati espongono una pagina di risultati. Se compare una paginazione
riconosciuta, il batch segnala l'incompletezza. Test locali con `mvn -Dtest=InterviewebSourceTest,JobServiceTest,SourceProfilesTest test`.
