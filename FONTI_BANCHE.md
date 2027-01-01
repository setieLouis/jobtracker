# Portali bancari per offerte in Italia

Verifica del 1° gennaio 2027. Le 12 sorgenti italiane e le 4 internazionali si affiancano a Intesa, UniCredit, BPER, Fineco e Banco BPM. Sono attive fuori dal profilo `mock`. La proprietà facoltativa `jobs.portal-delay-ms` regola la pausa tra le richieste della stessa sorgente (1000 ms).

## Altre sorgenti italiane

I conteggi riportano le schede analizzate durante le prove in sola lettura, incluse quelle scartate. Per le offerte datate si importa solo il giorno corrente in Italia. Nessuna delle schede datate è stata selezionata durante la verifica.

| Portale | Sorgente | Schede | Verifica |
|---|---|---:|---|
| [BNL](https://www.bnpparibas.it/it/lavora-con-noi/offerte-di-lavoro/?entity%5B%5D=bnl) | BNL | 13 | Filtro BNL su ogni pagina e sedi italiane |
| [Banca Ifis](https://posizioniaperte.bancaifis.it/?cngLanguage=ITA) | BANCA_IFIS | 26 | Data nell’elenco, RAL nella scheda |
| [Credem](https://hczf.fa.em2.oraclecloud.com/hcmUI/CandidateExperience/it/sites/CX_1/jobs) | CREDEM | 28 | Oracle HCM, due pagine |
| [Banca Mediolanum](https://mediolanum.csod.com/ats/careersite/search.aspx?site=5&c=mediolanum) | MEDIOLANUM | 17 | 16 senza data dopo il filtro |
| [Mediobanca](https://www.mediobanca.com/it/lavora-con-noi/posizioni-aperte.html) | MEDIOBANCA | 12 | Intervieweb, paese Italia |
| [Banca del Piemonte](https://www.bancadelpiemonte.it/chi-siamo/lavora-con-noi/) | BANCA_PIEMONTE | 0 | Widget e catalogo Intervieweb vuoti. Verificare i campi al primo annuncio reale |
| [AideXa](https://aidexa.factorial.it/) | AIDEXA | 3 | 3 senza data |
| [Cherry Bank](https://www.cherrybank.it/lavora-con-noi/posizioni-aperte/) | CHERRY_BANK | 2 | 2 senza data, link comune e ID del modulo |
| [Banca Profilo](https://www.bancaprofilo.it/lavora-con-noi/) | BANCA_PROFILO | 10 | 9 senza data, ID derivato dall’ancora |
| [Gruppo BCC Iccrea](https://fa-exnq-saasfaprod1.fa.ocs.oraclecloud.com/hcmUI/CandidateExperience/it/sites/CX_1/jobs) | ICCREA | 10 | Oracle HCM |
| [Cassa Centrale Banca](https://jobs.cassacentrale.it/search/?locale=it_IT) | CASSA_CENTRALE | 10 | SAP SuccessFactors |
| [Sparkasse](https://jobs.sparkasse.it/search/?locale=it_IT) | SPARKASSE | 12 | SAP SuccessFactors, escluse candidature spontanee |

Al primo avvio in produzione le 30 offerte senza data possono generare notifiche se ancora presenti e mai importate. Gli ID in `undated_jobs_seen` impediscono un nuovo invio dopo la scadenza delle offerte. Un cambio di ID sul portale può far apparire un annuncio come nuovo.

## Istituti con portale condiviso o reindirizzato

Non producono un evento di scansione separato. La copertura dipende dalle posizioni effettivamente pubblicate sul portale di destinazione.

| Istituto | Gestione |
|---|---|
| [BCC Roma](https://fa-exnq-saasfaprod1.fa.ocs.oraclecloud.com/hcmUI/CandidateExperience/it/sites/CX_1/job/395) | Iccrea, con denominazione esplicita nella descrizione breve |
| [BCC Milano](https://www.bccmilano.it/template/default.asp?i_menuID=64119) | Stessa regola Iccrea, candidatura diretta separata |
| [illimity](https://www.bancaifis.it/comunicati-stampa/banca-ifis-completata-oggi-la-fusione-per-incorporazione-di-illimity-bank-in-banca-ifis/) | Incorporata in Banca Ifis |
| [Popolare di Sondrio](https://www.popso.it/) | Rimanda a BPER, vedi [limiti del portale](BPER.md) |
| [Banca Akros](https://www.bancaakros.it/lavora-con-noi/) | Rimanda a Banco BPM |
| [Banca CF+](https://www.bancacfplus.it/) | Rimanda a Banca Sistema, ancora da integrare |

## Controllo manuale

Questi portali non generano notifiche né eventi di scansione.

| Istituto | Esito e prossimo controllo |
|---|---|
| [Crédit Agricole Italia](https://jobs.credit-agricole.it/) | Chiusura temporanea, riprovare dal 5 gennaio 2027 |
| [MPS](https://lavoraconnoi.mps.it/careersection/ex/joblist.ftl) | Taleo vuoto, serve una scheda reale per verificare il formato |
| [Banca Sistema](https://careers.bancasistema.it/jobs.php) | Arca24 senza risultati, riprovare con una posizione aperta |
| [Banca Sella](https://sellagroup.wd3.myworkdayjobs.com/it-IT/id01) | Workday richiede verifica interattiva, HTTP 429 |
| [Banca Generali](https://gogenerali.com/home/jobs) | Portale dinamico di gruppo, verificare il filtro per la banca |
| [Widiba](https://www.widiba.it/) | Nessun elenco verificato, pagina consulenti non raggiungibile |
| [Popolare di Puglia e Basilicata](https://www.bppb.it/career/) | Candidatura spontanea |
| [Popolare del Lazio](https://www.bplazio.it/lavora-con-noi/) | Candidatura spontanea |
| [Agricola Popolare di Sicilia](https://baps.it/lavora-con-noi/) | Invio CV via email |
| [Banca Progetto](https://www.bancaprogetto.it/it/careers) | HTTP 403, controllare [LinkedIn](https://www.linkedin.com/company/banca-progetto/jobs/) |
| [Banca Finnat](https://www.bancafinnat.it/it/services/76/Lavora-con-noi) | Invio CV generico |
| [Banca Investis](https://www.bancainvestis.com/) | Nessun elenco verificato, controllare i post aziendali |

## Banche internazionali in Italia

Verifica in sola lettura del 1° gennaio 2027. Le quattro sorgenti importano solo annunci con sede in Italia e data di pubblicazione del giorno corrente. Nessuno dei 44 annunci analizzati era del giorno della verifica.

| Portale | Sorgente | Annunci analizzati |
|---|---|---:|
| [Deutsche Bank](https://careers.db.com/professionals/search-roles/) | DEUTSCHE_BANK | 23 |
| [Citi](https://jobs.citi.com/location/italy-jobs/287/3175395/2) | CITI | 2 |
| [ING](https://careers.ing.com/en/location/italy-jobs/2618/3175395/2/1) | ING | 18 |
| [Barclays](https://search.jobs.barclays/location/italy-jobs/13015/3175395/2) | BARCLAYS | 1 |

Deutsche Bank usa il filtro paese 86 del catalogo BeeSite e verifica il codice IT nelle sedi. Il link porta direttamente alla candidatura Workday. Il catalogo non fornisce la RAL.

Citi, ING e Barclays usano lo stesso lettore. Per ogni scheda il lettore controlla la sede nei dati strutturati JobPosting e cerca una RAL esplicita nella descrizione. Verifica che il numero di ID distinti coincida con il totale dichiarato dal portale. Una scansione incompleta viene segnalata come errore.
