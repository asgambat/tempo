# Plan 014 — Companion telefono ⇄ watch (Wearable Data Layer)

**Base commit:** `develop` @ 2026-11-30 · **Categoria:** feature (Fase 5 del piano 010) · **Sforzo:** M (≈2 settimane) · **Rischio:** medio-alto
**Stato:** IMPLEMENTATO (2026-12-01) — fasi 5.0–5.4 scritte e compilate (`:companion`, `:wear`), **non verificate su dispositivi**; scostamenti in §16; **requisito: companion opzionale, app standalone** (§1)

## Risposta breve

Il companion è **una comodità, non un requisito**: il watch resta standalone e configurabile a mano.
Il Data Layer trasporta **intenzioni, non file**: credenziali (una volta), un sottoinsieme di
impostazioni, e la richiesta "scarica questi album sul watch". I file li scarica il watch
direttamente dal server Subsonic, con le sue credenziali: nessun trasferimento audio via Bluetooth.

Telefono: nuovo modulo `:companion` (Java, `play-services-wearable`) incluso **solo** dai flavor
`tempo` e `play`; il `main` resta senza GMS grazie a un bridge registrato da `Flavors`, come già
accade per Cast. Watch: `play-services-wearable` in `:wear`, con chiamate protette e degradazione
silenziosa se GMS non c'è. **Il companion non è mai un prerequisito**: senza telefono, senza GMS o
senza l'app aggiornata dall'altra parte, il watch resta completo e utilizzabile.

## 1. Requisito: companion opzionale, app standalone

Questo non è un'opzione da valutare, è il vincolo di progetto:

1. **Nessuna funzione del watch dipende dal companion.** Setup credenziali, libreria, ricerca,
   playlist, player, coda, download, import e gestione spazio funzionano con il solo watch.
2. **Nessuna dipendenza da GMS (o HMS) per l'app standalone.** Se Play Services non è disponibile,
   il companion si disattiva, le voci relative spariscono e non c'è nessun crash. L'APK resta
   installabile e utilizzabile su un watch senza GMS.
3. **Ogni cosa inviata dal telefono è replicabile a mano sul watch**: credenziali dal wizard
   (`WEAR-SCREENS.md` §12), impostazioni dalla schermata Impostazioni, download dal dettaglio album.
   Il Data Layer è una scorciatoia, non un percorso esclusivo.
4. **`notquitemy` non ha companion** (telefono senza GMS): il watch di chi usa quel flavor resta
   standalone e non perde nulla.

Conseguenze tecniche obbligatorie:

- `:wear` dichiara `play-services-wearable` solo per il companion, senza `<uses-library>` required e
  senza assumere la presenza di GMS; ogni chiamata passa da `GoogleApiAvailability` + `try/catch`.
- Le voci UI del companion ("Invia al watch", categoria Wear OS) sono visibili solo se il bridge è
  registrato e il nodo è raggiungibile: nessuna voce morta, nessun errore se manca tutto.
- Test dedicato su watch senza GMS: l'app deve aprirsi, configurare il server e riprodurre.
- Il companion non può essere usato per sbloccare funzioni: non esiste un percorso "solo con
  telefono".

Nota su HMS: il piano non usa Huawei Mobile Services. Se in futuro servisse un trasporto alternativo,
andrebbe dietro lo stesso bridge e resterebbe opzionale, non un requisito.

## 2. Perimetro

**Dentro**

- Handshake e capability: il telefono vede il watch solo se l'app è installata e aggiornata.
- Invio credenziali una tantum, con conferma sul watch se esiste già un account diverso.
- Invio di un sottoinsieme di impostazioni (tetto download, solo Wi-Fi, sfratto automatico).
- Richiesta di download di album (max 20 per richiesta), con esito.
- Stato del companion e "scollega" su entrambi i lati.

**Fuori**

- Trasferimento di file audio o artwork via Data Layer/Bluetooth (lento e inutile: il watch ha rete).
- Sincronizzazione bidirezionale di coda, preferiti, cronologia o play queue.
- Companion per `notquitemy` (senza GMS sul telefono, per scelta di progetto).
- Setup automatico senza conferma sul watch.

## 3. Architettura

```
:app (Java)
├── main: interfaces/WearTransfer.java      interfaccia + holder statico, nessun GMS
├── main: util/WearTransferHolder.java      registrato da Flavors all'avvio
├── tempo|play: Flavors.java                registra l'implementazione reale
└── tempo|play deps: implementation project(':companion')

:companion (library, Java + play-services-wearable)
├── WearCompanionClient                     NodeClient/CapabilityClient/MessageClient/DataClient
├── CompanionPayloads                       JSON versionato (Gson già nel progetto)
└── CompanionSettingsActivity/Fragment      pagina "Wear OS" in Impostazioni

:wear (Kotlin)
├── companion/CompanionListenerService      WearableListenerService (message + data)
├── companion/WearCompanionState            account, richieste, stato
└── companion/WearCompanionUi               stato in Impostazioni + conferme
```

- **Perché un modulo**: `play-services-wearable` non deve entrare nel classpath di `notquitemy` né
  nel `main`. Con `tempoImplementation project(':companion')` e `playImplementation ...` il flavor
  senza GMS non vede proprio le classi.
- **Perché il bridge**: `main` non può riferirsi a `:companion` (non è sul classpath di
  `notquitemy`). `WearTransfer` è un'interfaccia in `main`; `Flavors.initializeWearTransfer(context)`
  registra l'implementazione reale nei flavor con GMS e non fa nulla in `notquitemy`. Stesso schema di
  `Flavors.initializeCastContext`.
- Il codice del companion resta **Java**, come il resto di `:app` (AGENTS §5.1); il lato watch è
  Kotlin perché `:wear` è Kotlin.

## 4. Protocollo

Versione **1**, JSON dentro `DataMap`/payload con campo `version`; il ricevente rifiuta versioni
maggiori della propria e risponde `VERSION_MISMATCH`.

| Tipo | Trasporto | Path | Payload | Risposta |
|---|---|---|---|---|
| `HELLO` | message | `/tempo/hello` | `version`, `appVersion`, `accountHash`, `capabilities` | message `HELLO_ACK` |
| `CREDENTIALS` | **message** | `/tempo/account` | URL, utente, password **oppure** token+salt, `lowSecurity`, `serverId`, `serverName`, `requestId` | message `ACCOUNT_ACK` (`applied`/`needs_confirmation`/`rejected`) |
| `SETTINGS` | data item | `/tempo/settings` | tetto download GB, solo Wi-Fi, sfratto automatico, `updatedAt` | data item `/tempo/status` |
| `DOWNLOAD_REQUEST` | data item + message di wake | `/tempo/downloads/<requestId>` | `albumIds[]` (max 20), nomi, dimensione stimata, `requestedAt` | data item `/tempo/ack/<requestId>` (`queued`/`no_space`/`unknown_album`) |
| `REVOKE` | message | `/tempo/revoke` | `requestId` | `REVOKE_ACK` |

Regole:

- **Credenziali solo su `MessageClient`**: i messaggi non vengono persistiti nello store del Data
  Layer; un `DataItem` con la password resterebbe replicato su entrambi i nodi. Il resto (richieste e
  impostazioni) usa `DataItem`, che sopravvive alla disconnessione e si sincronizza alla riconnessione.
- `requestId` UUID su ogni operazione: deduplica lato watch (stesso id = già applicato, si risponde
  con lo stesso esito).
- Limiti: un messaggio ≤ 100 KB; 20 album stanno in pochi KB. Oltre 20 album la richiesta viene
  spezzata in più `DOWNLOAD_REQUEST`.
- Ritmo: al massimo un `CREDENTIALS` al minuto; richieste duplicate ignorate.

## 5. Sicurezza e privacy

- Il Data Layer è cifrato end-to-end tra i dispositivi accoppiati, ma **non è un canale per
  segreti persistiti**: per questo le credenziali viaggiano solo come messaggio.
- Niente log di URL/password/token (la regola di `AGENTS.MD` §8 vale anche nel companion).
- Sul watch: se **non** esiste un account, le credenziali si applicano e si mostra una notifica
  "Account configurato dal telefono"; se esiste un account con **serverId diverso** si chiede
  conferma con notifica azionabile ("Sostituisci" / "Ignora"), mai sovrascrittura silenziosa.
- Se il `serverId` è lo stesso, si aggiorna solo la password/token (caso tipico: password cambiata).
- "Scollega" disabilita il companion e cancella le richieste pendenti; **non** cancella l'account
  del watch, che si rimuove solo dal watch (v. `WEAR-SCREENS.md` §12.9).
- Il telefono non legge mai credenziali dal watch: il flusso è a senso unico (telefono → watch).
- `accountHash = SHA-256(serverId + username)` serve solo a capire se i due lati parlano dello stesso
  account, senza trasmettere altro.

## 6. Flusso credenziali

```
Telefono: Login → server in uso → menu "Invia al watch"
   → verifica nodo con capability tempo_wear_companion
   → conferma "Inviare le credenziali di <server> al watch?"
   → MessageClient /tempo/account
Watch: CompanionListenerService.onMessageReceived
   → valida versione e campi
   → nessun account? applica + notifica
   → account diverso? notifica con conferma
   → ACCOUNT_ACK (message)
Telefono: toast "Inviato" / "Watch non raggiungibile" / "Aggiorna l'app sul watch"
```

- L'azione compare solo se esiste un nodo raggiungibile con la capability: niente voci morte.
- Se il watch è offline, il messaggio non viene consegnato: il telefono lo dice subito, non finge
  successo. Il tentativo resta riproponibile a mano.
- Dopo l'invio, il watch è autonomo: il telefono non viene più contattato per funzionare.

## 7. Impostazioni sincronizzate

| Impostazione | Default watch | Effetto |
|---|---|---|
| Tetto download | 8 GB (2/4/6/8) | cap della cache download |
| Solo Wi-Fi | off | blocca i download su LTE |
| Sfratto automatico | on | LRU oltre il tetto, con le regole di `WEAR-SCREENS.md` §13.4 |

- Unidirezionale: il telefono **scrive**, il watch applica e riporta lo stato in `/tempo/status`.
- Se l'utente modifica un valore sul watch, quella scelta resta locale finché il telefono non invia
  di nuovo: niente merge, niente conflitti silenziosi. Il telefono mostra l'ultimo stato ricevuto con
  data e ora.
- Impostazioni non sincronizzate: audio (buffer, qualità), tema, scrobble, shuffle/repeat.

## 8. Richiesta di download

- Telefono: menu della pagina album (`res/menu/album_page_menu.xml`, `AlbumPageFragment`) → **"Invia
  al watch"**, con conferma e dimensione stimata. Stima = somma dei `size` dei brani, fallback
  durata × bitrate.
- Watch: `CompanionListenerService` legge il `DataItem`, verifica spazio e cap (stesse regole di
  `WEAR-SCREENS.md` §13.4), accoda con `DownloadManager` e scrive l'esito in
  `/tempo/ack/<requestId>`.
- Telefono: mostra "Richiesta inviata", senza aspettare l'esito dentro l'app; l'esito reale è una
  notifica sul watch ("Download completato" / "Spazio insufficiente").
- Deduplica: se lo stesso album è già scaricato o in coda sul watch, l'ack è `queued` con
  `alreadyPresent = true`, nessun doppio download.

## 9. Errori e casi limite

| Caso | Comportamento |
|---|---|
| Nessun nodo con la capability | voce nascosta; se già visibile: "Watch non raggiungibile" |
| Watch app non installata | idem; nessun tentativo di installazione |
| Bluetooth/spedizione spenta | messaggio di errore, nessun code di retry infinito |
| Version mismatch | "Aggiorna l'app sul watch" / "Aggiorna Tempo sul telefono" |
| Payload oltre i limiti | richiesta spezzata in più item; errore solo se un album supera i limiti |
| Spazio insufficiente sul watch | ack `no_space` + notifica con "Libera spazio" |
| Account diverso | conferma sul watch; se ignorata, nessuna modifica |
| Richiesta duplicata | stesso `requestId` → stesso esito, nessuna azione |
| GMS assente sul watch | companion disabilitato, app standalone intatta; nessun crash |
| `notquitemy` | nessun companion per scelta: la voce non esiste |
| Ripasso di accoppiamento | il nodeId cambia: il telefono riscopre la capability, le richieste vecchie restano sul watch ma scadono dopo 7 giorni |
| Telefono senza rete | le credenziali si possono inviare lo stesso (sono dati locali); i download li fa il watch con la sua rete |

## 10. Modifiche a `:app` e `:wear`

**`:app`**

- `settings.gradle`: `include ':companion'`.
- `app/build.gradle`: `tempoImplementation project(':companion')`, `playImplementation project(':companion')`.
- `interfaces/WearTransfer.java` + `util/WearTransferHolder.java` in `main`; `Flavors` per flavor
  registra (o no) l'implementazione.
- `res/xml/global_preferences.xml`: categoria **Wear OS** (visibile solo se il bridge è registrato),
  con stato, "Invia impostazioni", "Scollega watch".
- `res/menu/login_page_menu.xml`: "Invia al watch" sul server in uso.
- `res/menu/album_page_menu.xml`: "Invia al watch".
- Stringhe in `values` + `values-it`.

**`:wear`**

- Dipendenza `play-services-wearable`; `CompanionListenerService` dichiarato nel manifest con
  l'action del listener (`com.google.android.gms.wearable.BIND_LISTENER`, da confermare sulla
  versione scelta).
- `res/values/wear.xml` con `<string-array name="android_wear_capabilities">` →
  `tempo_wear_companion`.
- UI in Impostazioni: stato companion, ultimo account ricevuto, "Dimentica companion".
- Ogni chiamata GMS protetta: `GoogleApiAvailability.isGooglePlayServicesAvailable` +
  `try/catch`, nessun crash se manca.

## 11. Fasi

| Fase | Contenuto | Stima |
|---|---|---|
| 5.0 | modulo `:companion`, bridge `WearTransfer`, capability, handshake, stato; prova di degradazione senza GMS | 3 giorni |
| 5.1 | credenziali (invio, conferma sul watch, ack, casi limite) | 3 giorni |
| 5.2 | impostazioni (data item, UI su entrambi i lati, stato) | 1–2 giorni |
| 5.3 | richieste di download (menu album, coda, ack, spazio) | 3 giorni |
| 5.4 | rifiniture, stringhe, prove incrociate, documentazione | 2 giorni |

## 12. Verifica

Non c'è emulatore Wear in questo ambiente: servono telefono + watch reali.

- [ ] Installazione su entrambi; la voce "Invia al watch" compare solo con watch raggiungibile.
- [ ] Invio credenziali su watch vergine → account applicato, notifica, browse funzionante senza telefono.
- [ ] Invio su watch con account diverso → conferma; "Ignora" non cambia nulla.
- [ ] Password cambiata sul server → nuovo invio con stesso `serverId` → aggiornamento senza conferma.
- [ ] Watch offline durante l'invio → il telefono dice "non raggiungibile", nessun falso successo.
- [ ] Version mismatch (build vecchia sul watch) → messaggio azionabile, nessun crash.
- [ ] Invio impostazioni → il watch mostra i nuovi valori; modifica sul watch e nuovo invio → vince il telefono.
- [ ] Richiesta download album → coda sul watch, ack, notifica di completamento.
- [ ] Richiesta con spazio insufficiente → ack `no_space`, notifica con "Libera spazio".
- [ ] Stessa richiesta due volte → un solo download.
- [ ] `notquitemy` → nessuna voce Wear, nessuna dipendenza GMS nel classpath.
- [ ] Telefono spento o scollegato dal primo avvio: setup manuale, download e riproduzione funzionano
      esattamente come con il companion (requisito §1).
- [ ] Watch senza GMS (se disponibile) → app funzionante, companion spento, nessun crash.

## 13. Rischi

- **Regressione del requisito di standalone** (§1): il rischio vero è che una funzione nuova assuma
  il companion o GMS. Va impedito per costruzione (bridge opzionale, UI nascosta, nessun percorso
  esclusivo) e verificato con il test su watch senza GMS.
- **Affidabilità del Data Layer**: consegna best-effort, latenza variabile, nodi che cambiano id dopo
  il re-pairing. Per questo le richieste usano `DataItem` + ack e non solo messaggi.
- **Credenziali**: un canale che trasporta password va trattato come tale (solo messaggi, niente log,
  conferma sul watch). Un errore qui è più grave di un companion mancante.
- **Doppia manutenzione**: `:companion` è codice nuovo, non condiviso con `:wear`; i payload vanno
  versionati e testati su entrambi i lati.
- **Play Store**: un'app watch pubblicata richiede quasi sempre un companion; questo piano lo
  fornisce per `tempo`/`play`, ma `notquitemy` resta fuori per scelta.
- **Nessuna verifica qui**: tutto il flusso richiede due dispositivi fisici.

## 14. Riferimenti

- Wearable Data Layer (message/data/capability): <https://developer.android.com/training/wearables/data/overview>
- `WearableListenerService`: <https://developer.android.com/training/wearables/data/messages>
- Capability dichiarate in `res/values/wear.xml`:
  <https://developer.android.com/training/wearables/data/node#capabilities>
- Piano del modulo watch: [`010-wear-os-module.md`](010-wear-os-module.md) §Fase 5
- Design setup e account: [`../docs/WEAR-SCREENS.md`](../docs/WEAR-SCREENS.md) §12

## 16. Implementazione: scostamenti dal piano

1. **Bridge in `:core`, non in `:app` main.** `WearTransfer`, `WearTransferHolder`,`CompanionPayloads`
   e `CompanionStatus` vivono in `core/.../weartransfer/`. Il piano li metteva in `:app` main, ma
   `:companion` deve *implementare* l'interfaccia e non può dipendere da un'application: con il
   bridge in `:core` il flavor `notquitemy` resta senza GMS e le due parti condividono i tipi.
2. **Niente `HELLO`/`HELLO_ACK`.** L'handshake è la capability `tempo_wear_companion` dichiarata in
   `wear/src/main/res/values/wear.xml`: il telefono vede il watch solo se l'app è installata, e un
   `version` di protocollo maggiore della propria produce `rejected` con "Aggiorna Tempo sul
   telefono".
3. **Un solo canale di stato (`/tempo/status`) invece di `ACCOUNT_ACK`/`/tempo/ack/<id>`.** Il watch
   scrive esito, messaggio e valori correnti di download in un data item che il telefono legge per
   la riga "Stato del watch" della categoria Wear OS; le notifiche di esito arrivano sul watch.
4. **Account confrontato per URL + utente, non per `serverId`**, che il watch non salva
   (`SessionStore`). Il `serverId` viaggia comunque nel payload e finisce nell'`accountHash`.
5. **Nessuna deduplica per `requestId`** lato watch: un data item riscritto è idempotente e i
   download già presenti sono riconosciuti dal `DownloadManager`.
6. **UI del telefono tutta in `:app`** (categoria Wear OS in `global_preferences.xml`, voci nei menu
   login/album): `:companion` non dipende da AppCompat/Preference e resta una library di trasporto.
7. **`play-services-wearable` 19.0.0**; listener dichiarato con l'action legacy
   `com.google.android.gms.wearable.BIND_LISTENER`. Delle API 19.x si usano `MessageClient`,
   `DataClient` e `CapabilityClient` (`getCapability(String, int)`).

8. **`applicationId` del watch uguale a quello del telefono** (`com.cappielloantonio.tempo`): il
   Wearable Data Layer consegna messaggi e data item solo tra app con lo **stesso package name** e la
   **stessa firma** (documentazione Android: «The package name must match across devices», «The
   signature of the package must match across devices»). L'`applicationId` `...tempo.wear` scritto
   nel piano impediva qualunque scambio, senza errori visibili. Conseguenze: i nomi di classe nel
   manifest del watch sono qualificati per intero (il nome relativo `.WearApplication` verrebbe
   risolto sul package del telefono); il companion funziona solo con il flavor `tempo` e richiede
   APK firmati con la stessa chiave (la CI firma entrambi con `KEYSTORE_BASE64`); l'app del watch va
   reinstallata perché cambia package; la pubblicazione Play separata del watch non è più possibile
   senza il track del telefono.
9. **Collegamento solo dal telefono.** Oltre al menu della pagina dei server, l'invio dell'account
   è una voce della categoria **Wear OS** in Impostazioni ("Invia account all'orologio"): senza
   quella voce un utente già loggato non aveva nessun modo di collegare il watch. Il watch non ha
   un pulsante "collega": mostra la riga "Dal telefono" e, finché non riceve nulla, la voce che
   indica dove cercare l'azione sul telefono.

**Da verificare su device** (tutta §12): invio credenziali, conferma "Sostituisci/Ignora", setting
sync, richiesta download, degradazione senza GMS o con watch offline.

## 15. Diario

**2026-12-01 — Fase 5 implementata (compila, non provata su device).**
- `:core`: `WearTransfer` + `WearTransferHolder` + `CompanionPayloads` (protocollo v1) +
  `CompanionStatus`; `:companion` (library Java, `play-services-wearable 19.0.0`,
  `WearCompanionClient`); `:app` registra il bridge in `Flavors.initializeWearTransfer` (chiamato da
  `BaseActivity`), solo su `tempo`/`play`; `notquitemy` ha lo stub vuoto.
- `:app` UI: categoria **Wear OS** (stato, tetto, solo Wi-Fi, sfratto, invia impostazioni, scollega)
  nascosta se il bridge non c'è; "Invia al watch" nel menu server e nel menu album con conferma e
  stima della dimensione; stringhe EN/IT.
- `:wear`: `CompanionListenerService` (`BIND_LISTENER`), `CompanionBridge` (account con conferma,
  impostazioni, richieste di download via `MusicRepository.album` + `DownloadRepository`), notifiche
  con azioni `Sostituisci`/`Ignora`, `CompanionActionReceiver`, store locale e riga "Dal telefono"
  in Impostazioni con "Dimentica dati companion".
- Build: `:wear:compileDebugKotlin` e i tre flavor di `:app` (`tempo`, `notquitemy`, `play`)
  compilano; nessuna prova su telefono/watch (nessun device collegato).

**2026-12-13 — Collegamento reso possibile.**
- Trovato il motivo per cui il companion non poteva funzionare: `applicationId` diverso tra telefono
  e watch, mentre il Data Layer richiede package name **e** firma uguali. Portato `:wear` a
  `com.cappielloantonio.tempo` (namespace invariato), nomi di classe qualificati nel manifest.
- Aggiunta la voce "Invia account all'orologio" nella categoria Wear OS delle impostazioni del
  telefono e il payload condiviso `WearBridgeUi.accountPayload()`; sul watch, nella sezione "Dal
  telefono", una riga che spiega dove si trova l'azione finché non arriva nulla.

**2026-11-30 — Piano proposto.**
- Data Layer usato per **intenzioni**: credenziali via `MessageClient` (non persistite), impostazioni
  e richieste download via `DataItem` con ack; i file li scarica il watch dal server.
- Telefono: modulo `:companion` solo per `tempo`/`play`, bridge in `main` registrato da `Flavors`,
  nessun GMS nel classpath di `notquitemy`.
- Watch: `play-services-wearable` con chiamate protette; il companion è opzionale e degrada in
  silenzio se GMS manca.
- Fissato il requisito: **companion opzionale, app standalone**. Nessuna funzione del watch dipende
  dal telefono o da GMS/HMS; il Data Layer è una scorciatoia e ogni invio è replicabile a mano.
