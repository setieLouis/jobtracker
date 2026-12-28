# JobTracker — Prossime attività

## Correggere la lettura delle date nelle offerte Intesa multilingue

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
