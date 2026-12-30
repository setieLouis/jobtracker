# JobTracker — Prossime attività

## Kairo — ripartenza del 29 dicembre 2026

**Primo obiettivo** — scrivere `/start` due volte in chat privata, ricevere prima il benvenuto e poi il bentornato, trovare un solo profilo in MongoDB.

### Dove siamo

- Branch `feature/mongodb`. Il commit `68f75fb` salva il link delle offerte. Il commit `a250054` aggiunge il client di [@KairoJobsBot](https://t.me/KairoJobsBot). Entrambi risultano locali a fine sessione.
- Ultima suite Maven superata, 13 test su 13. Verificati `getMe`, ricezione di `/start` e invio reale di un messaggio di prova. L’utente ha confermato la ricezione.
- Il comando di verifica legge gli aggiornamenti una volta. Mancano ancora l’ascolto continuativo, la registrazione e le notifiche automatiche. Il primo `/start` di prova potrebbe essere ancora in attesa.
- Il token resta in `telegram-credentials.env`, escluso da Git, o nella variabile `TELEGRAM_BOT_TOKEN`. Non stamparlo nei log.

### 1. Sviluppare Kairo nel nuovo repository

La decisione aggiornata è descritta nel [manifesto di Kairo Bot](KAIRO_BOT_MANIFESTO.md). Per una nuova sessione allegare il manifesto e usare il prompt finale. Kairo riceverà i comandi tramite webhook HTTPS e gestirà utenti, matching e notifiche.

- [ ] Partire dal webhook simulato e dalla registrazione tramite `/start`.
- [ ] Migrare il client Telegram nel nuovo progetto. Dopo la configurazione del webhook dismettere il controllo basato su `getUpdates`.

### 2. Collegare JobTracker a Kairo

- [ ] Mantenere il batch su GitHub Actions e raccogliere gli ID delle offerte inserite.
- [ ] Integrare `POST /api/v1/scans/completed` con autenticazione e recupero persistente delle consegne fallite, secondo il manifesto.

### 3. Verificare GitHub Actions

- [ ] Controllare le esecuzioni del 29 dicembre e distinguere gli avvii automatici da push e avvii manuali.
- [ ] Le modifiche a `.github/workflows/jobtracker.yml` e `README.md` sono ancora da committare e pubblicare. I cinque nuovi orari italiani (08:17, 11:23, 14:37, 19:13, 22:43) saranno attivi solo dopo la pubblicazione sul branch predefinito.
- [ ] Dopo la pubblicazione confrontare l’orario nel nome di ogni esecuzione con l’avvio effettivo e verificare l’esito di `import-jobs`.

## Attività successive per la ricerca internazionale

### Correggere la lettura delle date nelle offerte Intesa multilingue

Nella scansione del 28 dicembre 2026, 129 schede su 229 hanno prodotto il warning `Data assente nella scheda`. Almeno una riportava la data del giorno ed è stata scartata. Verificare le altre prima di attribuire tutti i warning alla stessa causa.

### Caso da riprodurre

La [scheda di Belgrado, ID 1469436433](https://jobs.intesasanpaolo.com/job/Beograd-Diler-za-devizno-i-nov%C4%8Dano-trgovanje/1469436433/) mostrava `Datum: 28. 12. 2026.`. Nell’HTML erano presenti entrambi gli elementi seguenti.

```html
<meta itemprop="datePosted" content="Mon Dec 28 00:00:00 UTC 2026">
<span xml:lang="sr-RS" lang="sr-RS" data-careersite-propertyid="date" class="rtltextaligneligible">28. 12. 2026.
    </span>
```

Risultato atteso per la scansione del 28 dicembre 2026 — `2026-12-28`, esito `ACCETTATA`.

### Attività

- [ ] Confrontare 4–5 altre schede con warning, includendo se possibile slovacco e ungherese. Annotare lingua, selettori presenti e formati osservati.
- [ ] Aggiornare `IntesaSanpaoloSource.publishedOn()` seguendo l’ordine sotto. Se un valore manca o non è interpretabile, provare la fonte successiva.
  1. Leggere `content` da `meta[itemprop=datePosted]` con locale inglese per il formato osservato. Distinguere la pubblicazione dalla scadenza `validThrough`.
  2. Leggere `span[data-careersite-propertyid=date]` usando `lang` o `xml:lang` per interpretare il testo, incluso il formato serbo con punto finale.
  3. Cercare `datePosted` nel JSON-LD.
  4. Conservare il riconoscimento del testo italiano e inglese.
- [ ] Registrare il warning con l’ID solo dopo aver esaurito le fonti. Mantenere invariato il filtro sulle offerte di oggi.

### Verifica

- [ ] In `IntesaSanpaoloSourceTest`, verificare separatamente il meta tag e lo span serbo, poi un meta tag non valido con span valido.
- [ ] Verificare la precedenza del meta tag, i casi italiano, inglese e JSON-LD e una scheda senza date leggibili.
- [ ] Eseguire `mvn test` e un batch con i profili `local,intesa,batch`. Confrontare i warning sullo stesso campione di schede e documentare quelli ancora presenti.
