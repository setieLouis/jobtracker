# JobTracker

Con Java 21 e Maven 3.9, dalla cartella del progetto esegui `mvn test` per i test e `mvn spring-boot:run` per l'avvio.

Il servizio importa subito le offerte simulate di Intesa e ripete la lettura alle 08, 13 e 19 (Europe/Rome). Per una sola esecuzione programmata alle 08 usa:

```bash
JOBS_CRON='0 0 8 * * *' mvn spring-boot:run
```

Per provare la deduplicazione imposta `JOBS_CRON='*/10 * * * * *'`. Nei log vedrai due offerte nuove all'avvio e zero nelle successive letture della stessa giornata.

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

Per eseguire una sola importazione da Intesa sul database locale:

```bash
mvn spring-boot:run -Dspring-boot.run.profiles=local,intesa,batch
```

Per una singola prova con dati simulati usa `local,batch`. Per leggere gli annunci e fermare MongoDB:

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

Il database è `jobtracker`. L'utente deve poter scrivere nella collection `job_offers` e creare indici. Anche il profilo predefinito salva le offerte simulate nel database configurato. Per tenere separati i dati simulati da quelli reali usa un'istanza locale per le prove.

La chiave `_id` identifica l'offerta. Per gli annunci reali, `url` contiene il link diretto alla scheda Intesa. Se manca, viene aggiunto quando l'offerta viene nuovamente importata, senza modificare `createdAt`. La data di pubblicazione è una stringa ISO in `publishedOn`. L'indice TTL sul campo BSON Date `createdAt` scade dopo 86.400 secondi dalla prima rilevazione. I duplicati non rinnovano la scadenza. MongoDB elimina i documenti in background, quindi possono restare visibili per qualche tempo dopo la scadenza.

I test Maven usano un server MongoDB simulato in memoria e non richiedono Atlas.

## Portale Intesa Sanpaolo

Il profilo predefinito usa i dati simulati. Per interrogare il portale pubblico con Java 21 esegui:

```bash
mvn package
java -jar target/jobtracker-0.1.0.jar --spring.profiles.active=intesa
```

Il profilo `intesa` limita la ricerca alle offerte in Italia con il filtro del portale `optionsFacetsDD_country=IT` su ogni pagina. La sorgente legge le pagine in ordine di data decrescente e apre le singole schede per verificare la data. Si ferma alla prima scheda con data precedente a oggi oppure alla fine dei risultati. Se la data manca o non è leggibile, registra un avviso e prosegue. Se il portale restituisce risultati fuori ordine, eventuali offerte di oggi successive alla prima scheda più vecchia possono sfuggire. L'intervallo tra richieste è di un secondo (`intesa.delay-ms`). La località rimane vuota quando manca nella riga. I log segnalano eventuali schede saltate. Se il portale è irraggiungibile il servizio riprova al prossimo orario programmato.

I test HTTP usano un server locale con HTML simulato. Per verificare l'accesso al portale controlla i log dell'importazione con il profilo intesa.

## GitHub Actions

Il workflow JobTracker esegue build e test su push e pull request. Solo le esecuzioni manuali e programmate avviano anche l'importazione reale. Il profilo `batch` disabilita il cron interno, esegue una sola importazione e chiude Spring. Il profilo `intesa` seleziona il portale reale.

1. In Settings → Environments → mongo → Environment secrets crea il secret `MONGODB_URI`. Copia solo la URI completa, senza virgolette o prefisso.
2. Crea un service account Atlas dedicato al progetto con ruolo Project Network Access Manager. Aggiungi nello stesso environment i secret ATLAS_PROJECT_ID (ID progetto di 24 cifre esadecimali), ATLAS_CLIENT_ID e ATLAS_CLIENT_SECRET. Se l'organizzazione richiede una lista IP anche per le API amministrative, serve un runner con uscita già autorizzata. Limita l'environment al branch predefinito e proteggi le modifiche al workflow.
3. Pubblica il workflow sul branch predefinito. In Actions → JobTracker → Run workflow seleziona quel branch e verifica i log. L'esecuzione scrive su Atlas.

Il calendario usa Europe/Rome alle 08, 13 e 19. GitHub può ritardare gli avvii. Per eseguire il batch localmente con la stessa configurazione usa `java -jar target/jobtracker-0.1.0.jar --spring.profiles.active=intesa,batch` dopo `mvn verify`.

Prima dell'importazione il runner rileva l'IPv4 pubblico tramite ipify e verifica la lista IP del progetto. Se manca una regola, ne crea una temporanea per quel solo IP. Attende lo stato ACTIVE e al termine tenta di rimuovere la propria regola anche in caso di errore. In caso di interruzione la regola scade dopo 30 minuti. Le regole preesistenti restano invariate.

## Consegna a Kairo

Il workflow di importazione usa i profili `intesa,batch,kairo`. Configura i due secret `KAIRO_API_KEY` e `KAIRO_API_UR` nell’environment GitHub `mongo`. Il secondo contiene l’URL base HTTPS, senza il percorso `/api/v1`. Per compatibilità il workflow accetta anche `KAIRO_API_URL` come secret o variabile. Se manca uno dei due valori, lo step si ferma prima di avviare Java. Test e build non richiedono credenziali.

```bash
export KAIRO_API_UR=https://kairo-0gz0.onrender.com
read -rs -p "Chiave Kairo " KAIRO_API_KEY
export KAIRO_API_KEY
```

Per un batch reale da terminale, imposta la connessione allo stesso database Atlas letto da Kairo. Dalla radice del progetto il client legge `src/main/resources/kairo.env` se manca la variabile d’ambiente `KAIRO_API_KEY`. Il file accetta chiave e URL nel formato `NOME=valore`, anche tra virgolette. È escluso dal JAR e da Git. In produzione usa le variabili d’ambiente. Il timeout massimo per richiesta è configurabile con `KAIRO_TIMEOUT_SECONDS` (120 secondi di default).

Il comando seguente può inviare notifiche reali tramite Kairo.

```bash
mvn spring-boot:run -Dspring-boot.run.profiles=intesa,batch,kairo
```

Senza il profilo `kairo`, con il profilo `local` o con dati simulati il client resta disattivato. Per le prove usa `mvn test` oppure `local,intesa,batch`.

Il batch salva nella collection `kairo_pending` una scansione con gli ID appena inseriti, anche quando la lista è vuota. Servono permessi di lettura, inserimento, aggiornamento e cancellazione sulla collection. Il client chiama `POST /api/v1/scans/completed` e poi `GET /api/v1/scans/{scanId}`. Ritenta fino a tre volte in totale per errori di rete, HTTP 429 e 5xx. Il replay della POST presuppone che Kairo deduplichi per `scanId`.

All’avvio successivo con Kairo attivo, il batch riprende le richieste pendenti. Per quelle già accettate verifica solo lo stato. Rimuove dalla coda le scansioni completate senza errori o offerte mancanti. Per esiti negativi controlla lo scanId nei log e verifica il problema su Kairo. Gli inserimenti delle offerte e la registrazione in coda sono operazioni separate. Un arresto tra le due può richiedere il recupero manuale degli ID prima della scadenza delle offerte.
