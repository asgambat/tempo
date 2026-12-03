# Plan 012 — Import di file locali su `:wear` (adb/SAF)

**Base commit:** `develop` @ 2026-11-30 · **Categoria:** feature (modulo `:wear`, Fase 3b del piano 010) · **Sforzo:** M (5–7 giorni) · **Rischio:** medio
**Stato:** IMPLEMENTATO (2026-12-01) — Fase 3b del piano 010; scostamenti nella sezione in testa a §1

## Risposta breve

Il watch non ha un file manager e il trasferimento da telefono/PC passa da **`adb` in modalità
wireless**. Il percorso più affidabile è una **cartella di ingresso nell'area privata dell'app**
(`getExternalFilesDir("import")`): `adb push` ci scrive senza permessi di storage e senza root, l'app
la scansiona e **copia** i file nella propria directory. La seconda strada è la **SAF** (`OpenDocumentTree`),
utile per chi ha i file già sul watch o li riceve da un'altra app, ma scomoda su 1.4".

Regola di base: **l'app tocca solo copie che ha creato lei**. I file originali dell'utente non vengono
mai spostati né cancellati, nemmeno quando si rimuove un import.

## 1. Perimetro

> **Stato dell'implementazione (2026-12-01).** Pipeline, `LocalFileEntity` (Room v2 con migrazione
> manuale), riproduzione `file://` e sweep sono in `wear/.../local/`. Scostamenti dal piano:
> - la SAF usa `ActivityResultContracts.OpenMultipleDocuments` (file multipli) invece di
>   `OpenDocumentTree` + `DocumentFile`: nessuna dipendenza nuova, niente enumerazione di alberi;
> - l'ingresso all'import è la schermata **Download** (sezione *Importati*), non Impostazioni;
> - niente schermata "Gestisci file locali": rimozione per album con conferma e "rimuovi tutti gli
>   import" nella stessa lista;
> - l'import non verifica la batteria e non mostra i motivi per singolo file (solo il conteggio
>   degli scartati).

**Dentro**

- Scansione di `filesDir`/`getExternalFilesDir("import")` e import da cartella o file singoli via SAF.
- Lettura tag (`MediaMetadataRetriever`), artwork incorporata, fallback su nome file.
- Deduplica idempotente (stesso file, stesso contenuto, stesso percorso modificato).
- `LocalFileEntity` in Room, visibilità nella libreria locale insieme ai download.
- Schermata di import (stati, riepilogo, errori) e di gestione (rimozione singola e totale).
- Pulizia all'avvio di file temporanei e righe orfane.

**Fuori**

- Sincronizzazione dei file dal telefono (companion, Fase 5) e trasferimento via Data Layer.
- Cartelle musicali del server (sono il ramo `Cartelle`, non file locali).
- Editing di tag, conversione di formato, normalizzazione del volume.
- Lettura da `MediaStore`/`/sdcard/Music`: su Wear è inaffidabile senza `MANAGE_EXTERNAL_STORAGE`,
  che non è ammesso.

## 2. Percorsi di ingresso

### 2.1 `adb` (percorso principale, anche in produzione)

```bash
# watch in debug wireless (docs/BUILD.md §2.1.2)
adb connect <ip>:<porta>

# copia nell'area privata dell'app: nessun permesso, nessun root
adb push ./album/ /sdcard/Android/data/com.cappielloantonio.tempo.wear/files/import/album/
```

Poi in Impostazioni → **Importa file locali** → "Scansiona". L'app legge
`getExternalFilesDir("import")`: su Android 11+ `adb push` in `Android/data/<pkg>/files/` funziona
senza `MANAGE_EXTERNAL_STORAGE` e i file sono già dell'app (stesso `applicationId`).

Vantaggi: nessuna UI da costruire sul watch, funziona con il debug wireless già documentato, adatto
al sideload. Limite: è un percorso "da sviluppatore"; per l'utente finale resta la SAF.

### 2.2 SAF (percorso utente)

- **Cartella**: `ActivityResultContracts.OpenDocumentTree` + `takePersistableUriPermission`. L'utente
  sceglie una cartella (tipicamente `Download`), l'app elenca i file supportati e li **copia**.
- **File singoli**: `OpenDocument` con `EXTRA_ALLOW_MULTIPLE`, massimo 20 file per volta (oltre, la
  conferma su schermo tondo diventa illeggibile).
- La copia è obbligatoria: un URI SAF può diventare illeggibile (permesso revocato, file spostato) e
  un player che dipende da un URI esterno è un player che smette di funzionare senza motivo.

## 3. Pipeline di import

```
1. Discovery      scan dir / SAF → lista (path o uri, size, mtime, ext)
2. Filtro         estensione in {mp3, flac, m4a, mp4, ogg, opus, wav}, size > 0, size < 500 MB
3. Validazione    MediaMetadataRetriever: durata > 0, MIME leggibile → altrimenti "non supportato"
4. Fingerprint    SHA-256(primi 64 KiB + size)  → localId = "local:" + fingerprint
5. Deduplica      regole di §5 (path, fingerprint, path modificato)
6. Copia          <destinazione>.tmp → fsync → rename in filesDir/local/<localId>.<ext>
7. Tag            titolo/artista/album/albumArtist/track/disc/year/durata
8. Artwork        embedded picture → downscale 512 px → JPEG in filesDir/local-artwork/<localId>.jpg
9. Room           insert/update di LocalFileEntity in transazione
10. Pulizia       tmp non referenziati, righe senza file, file senza righe (quarantena)
```

- Un file alla volta, su `Dispatchers.IO`, con `MediaMetadataRetriever` riusato e rilasciato: su un
  watch la memoria è poca e un import parallelo è un ANR che aspetta di succedere.
- **Nessun hashing dell'intero file**: 64 KiB + size bastano a distinguere i duplicati reali e
  costano pochi millisecondi anche su FLAC da 300 MB.
- Progresso: `n/total`, nome file corrente, errori accumulati. Annullamento: si ferma dopo il file in
  corso, i completati restano validi.

## 4. Tag e metadati

| Campo | Fonte | Fallback |
|---|---|---|
| titolo | tag TITLE | nome file senza estensione, underscore → spazio |
| artista | tag ARTIST | "Artista sconosciuto" |
| album | tag ALBUM | "Album sconosciuto" |
| album artist | tag ALBUMARTIST | artista |
| traccia / disco | tag TRACK / DISC (anche `"5/12"`) | 0 / 1 |
| anno | tag YEAR | 0 |
| durata | `METADATA_KEY_DURATION` | obbligatoria: senza durata il file è scartato |
| artwork | `getEmbeddedPicture` | nessuna: placeholder nell'UI |

- L'artwork incorporata può essere enorme: prima `inJustDecodeBounds`, poi downsample a 512 px lato
  massimo, JPEG qualità 85. Oltre 2 MB di picture grezza non si decodifica affatto.
- I tag non si riscrivono mai: il file copiato è identico all'originale.
- Stringhe di fallback in `values` + `values-it` (`import_unknown_artist`, `import_unknown_album`).

## 5. Identità e deduplica

| Caso | Riconoscimento | Azione |
|---|---|---|
| Stesso file già importato | stesso percorso relativo + stesso fingerprint | **skip**, conteggiato come "già presente" |
| Stesso contenuto da un'altra cartella | fingerprint uguale, percorso diverso | **skip** come duplicato |
| File ritaggato nello stesso percorso | stesso percorso, fingerprint diverso | **sostituzione**: si aggiorna la riga, si riscrive la copia, si tiene il `localId` vecchio |
| File diverso, stesso titolo | fingerprint diverso | **importa** (due master dello stesso brano sono legittimi) |
| Stesso brano scaricato dal server | confronto con `DownloadEntity` | **non** si deduplica: download e import convivono, con badge della sorgente |

Perché niente deduplica contro la libreria del server: due file con lo stesso titolo possono essere
master diversi (live, rimasterizzazione, featuring). Nasconderli automaticamente sarebbe una perdita
di dati silenziosa. La UI mostra la sorgente (`Download` / `Locale`) e lascia decidere.

`localId` stabile = chiave della coda, dei preferiti e delle playlist locali: un re-import dello
stesso contenuto non deve rompere la coda. Per questo si basa sul fingerprint e non sul percorso.

## 6. Modello dati

```kotlin
@Entity(tableName = "local_file", indices = [Index("fingerprint"), Index("artist", "album")])
data class LocalFileEntity(
    @PrimaryKey val localId: String,        // "local:<sha256>"
    val path: String,                       // copia in filesDir/local
    val originalPath: String?,              // provenienza (solo informativa)
    val fileName: String,
    val sizeBytes: Long,
    val fingerprint: String,
    val title: String,
    val artist: String,
    val album: String,
    val albumArtist: String,
    val track: Int,
    val disc: Int,
    val year: Int,
    val durationMs: Long,
    val mimeType: String,
    val artworkPath: String?,
    val importedAt: Long,
    val lastSeenAt: Long,
)
```

- `lastSeenAt` aggiornato a ogni scansione: serve alla pulizia, non alla libreria.
- Indice su `fingerprint` per la deduplica e su `(artist, album)` per l'ordinamento delle liste.
- Nessuna foreign key verso la coda: la coda referenzia `localId` e tratta un id sparito come item non
  disponibile (v. §8).

## 7. UI

### 7.1 Ingresso

Impostazioni → **File locali**: tre voci da 52 dp.

| Voce | Azione |
|---|---|
| Importa da cartella | SAF `OpenDocumentTree`, poi elenco e conferma |
| Importa file | SAF `OpenDocument` multiplo (max 20) |
| Scansiona `adb` | scansiona `getExternalFilesDir("import")`, con il comando `adb push` mostrato e copiabile |

La schermata "da adb" mostra il comando completo con l'`applicationId` reale: è documentazione
contestuale, non un'istruzione separata da ricordare.

### 7.2 Riepilogo e progresso

```
        ╭───────────────────╮
        │  Importa          │
        │  12 file · 640 MB │
        │  2 duplicati      │
        │  1 non supportato │
        │ ╭─────────────╮   │
        │ │  Importa    │   │  EdgeButton
        │ ╰─────────────╯   │
        ╰───────────────────╯
```

- Prima di copiare: conteggio, spazio richiesto, spazio libero; se non basta, si blocca con
  "Spazio insufficiente: servono X GB".
- Durante: `n/total`, nome file troncato, barra o anello di progresso, "Annulla".
- Alla fine: importati / già presenti / scartati con motivo (formato, durata illeggibile, troppo
  grande, spazio). Nessun toast: il riepilogo resta finché l'utente non esce.
- Batteria sotto il 20% e non in carica: avviso, non blocco (l'import può essere lungo).

### 7.3 Dove finiscono nell'app

- La schermata **Download** diventa **Locale** con due sezioni: **Scaricati** e **Importati**
  (design, riepilogo dello spazio e gestione: [`../docs/WEAR-SCREENS.md`](../docs/WEAR-SCREENS.md) §13).
- Badge di sorgente nelle righe (`Download` / `Locale`) e icona "non riproducibile" per formati che
  il decoder di piattaforma non gestisce (ALAC senza FFmpeg).
- `EdgeButton` "Riproduci tutto" agisce sulla sezione visibile.

### 7.4 Gestione e rimozione

Schermata **Gestisci file locali** (da Locale → chip "Gestisci"): righe da 52 dp con titolo, artista,
dimensione e **icona cestino 48 dp** (non swipe: su 192 dp un gesto distruttivo nascosto è un errore
in attesa). Conferma obbligatoria per la rimozione singola; "Rimuovi tutti gli import" con conferma e
dimensione totale.

## 8. Rimozione e coerenza con la coda

- Rimuovere un import = cancellare riga `LocalFileEntity`, copia in `filesDir/local` e artwork
  associata. **Mai** il file originale dell'utente (che l'app non ha mai toccato).
- Se il brano è nella coda: l'item diventa `UnavailableOffline` con "File rimosso" e le stesse azioni
  del player (§8.6 di `WEAR-SCREENS.md`): "Salta al prossimo disponibile".
- Se il brano è nei preferiti: il preferito resta ma non è riproducibile finché non si reimporta;
  la UI lo segnala.
- All'avvio, **sweep**: righe con file mancante → rimosse con log; file in `filesDir/local` senza riga
  → spostati in `quarantine/` (non cancellati: potrebbero essere un import interrotto a metà).
- File temporanei `.tmp` più vecchi di 24 h → cancellati.

## 9. Casi limite

| Caso | Comportamento |
|---|---|
| Import interrotto da riavvio | i `.tmp` vengono ripuliti, le righe già scritte restano valide |
| Spazio esaurito a metà | rollback del file corrente, errore "Spazio insufficiente", i precedenti restano |
| Permesso SAF revocato dopo la copia | nessun impatto: la copia è interna |
| File protetto da DRM / corrotto | scartato con motivo, non entra in Room |
| Due file con lo stesso nome in cartelle diverse | importati entrambi, percorsi diversi, `localId` diverso |
| File modificato fuori dall'app | rilevato da size/mtime alla scansione successiva; se il contenuto cambia → sostituzione |
| Nome file con caratteri strani o path traversal | nome sanificato, si usa sempre `localId` come nome della copia |
| Import di 500 file | consentito ma con riepilogo; elaborazione sequenziale, nessun parallelismo |

## 10. Prestazioni e batteria

- Un file alla volta, buffer 64 KiB in copia, nessuna lettura integrale in memoria.
- `MediaMetadataRetriever` creato una volta per file e rilasciato in `finally`.
- Inserimenti Room a batch di 50 in transazione.
- Artwork solo se richiesta dalla UI? No: estratta all'import (una volta), così la lista locale non
  decodifica a ogni scroll.
- Nessun upload, nessuna chiamata di rete durante l'import: è un'operazione locale, funziona in
  modalità aereo.

## 11. Sicurezza

- I file importati sono **input non fidato**: si valida estensione, dimensione, decodifica dei tag;
  niente esecuzione, niente parser di terze parti.
- Le copie stanno in `filesDir` (privato); il percorso di ingresso `getExternalFilesDir("import")` è
  scrivibile da `adb` ma resta nell'area dell'app.
- Nessun path costruito da input senza sanificazione: la destinazione è sempre `localId + ext`.
- Limite di 500 MB per file: un file enorme è più probabilmente un errore che un brano.

## 12. Fasi

| Fase | Contenuto | Stima |
|---|---|---|
| 3b.1 | Pipeline (scan, fingerprint, tag, copia atomica, `LocalFileEntity`) + sweep all'avvio | 2 giorni |
| 3b.2 | UI import (SAF, riepilogo, progresso, errori) e sezione Locale | 2 giorni |
| 3b.3 | Gestione e rimozione (singola, totale, conferme, coda) | 1 giorno |
| 3b.4 | Casi limite, stringhe, checklist su watch | 1 giorno |

## 13. Verifica

```bash
bash ./gradlew :wear:assembleDebug
adb install -r wear/build/outputs/apk/debug/wear-debug.apk
adb push ./test-audio/ /sdcard/Android/data/com.cappielloantonio.tempo.wear/files/import/
```

Checklist manuale:

- [ ] 3 file (mp3, flac, m4a) via `adb push` → "Scansiona" → compaiono in Locale con titolo/artista.
- [ ] Re-scan senza modifiche → 0 nuovi, 3 "già presenti".
- [ ] Copia dello stesso file in un'altra cartella → riconosciuto come duplicato.
- [ ] File con tag mancanti → fallback su nome file, nessun crash.
- [ ] `.txt` e file da 0 byte nella cartella → scartati con motivo.
- [ ] Ritag dello stesso file e nuovo scan → sostituzione, `localId` invariato, coda non rotta.
- [ ] Import da SAF (cartella Download) su watch → copia e visibilità.
- [ ] Rimozione singola → file e artwork spariti, riga in coda diventa "File rimosso".
- [ ] "Rimuovi tutti" → spazio liberato coerente con il totale mostrato.
- [ ] Riavvio a metà import → nessun `.tmp` residuo, import ripetibile.
- [ ] Modalità aereo: import e riproduzione funzionano, nessuna richiesta di rete.

## 14. Rischi

- **Spazio**: 8 GB di download + import sulla stessa partizione da 32 GB. Il contatore in Impostazioni
  deve sommare download, import, cache streaming e artwork.
- **SAF su Wear**: il selettore di cartelle può essere lento o assente su alcuni watch; il percorso
  `adb` non deve dipendere dalla SAF (per questo è il principale).
- **Metadati sporchi**: durata 0, track `"5/12"`, album mancante. Le regole di §4 sono la difesa.
- **Coda e preferiti**: la stabilità di `localId` è un requisito, non un dettaglio; cambiarlo dopo
  l'import significa rompere la coda degli utenti.
- **Verifica**: qui non c'è watch né emulatore; tutta la checklist resta da eseguire sul dispositivo.

## 15. Riferimenti

- `ACTION_OPEN_DOCUMENT_TREE` / `OpenDocument`: <https://developer.android.com/guide/topics/providers/document-provider>
- `MediaMetadataRetriever`: <https://developer.android.com/reference/android/media/MediaMetadataRetriever>
- Debug wireless del watch: `docs/BUILD.md` §2.1.2, `docs/WEAR.md` §8
- Design delle schermate: [`../docs/WEAR-SCREENS.md`](../docs/WEAR-SCREENS.md)

## 16. Diario

**2026-12-01 — Implementato.**
- `local/LocalImporter`: scan `getExternalFilesDir("import")`, staging SAF, fingerprint SHA-256
  (primi 64 KiB + size), tag `MediaMetadataRetriever` con fallback su nome file, copia atomica
  `.tmp` → rename, artwork 512 px / JPEG 85, sweep di tmp vecchi, righe orfane e file senza riga
  (quarantena).
- `local/LocalRepository`: import sequenziale con progresso e riepilogo, elenco, rimozione per album
  e totale, coda `QueueTrack` con `localPath`.
- Room v2: `local_file` (indici su `fingerprint` e `(artist, album)`) e `local_path`/
  `local_artwork_path` su `queue_item`, con `Migration(1, 2)` scritta a mano perché lo schema non è
  esportato.
- UI in `ui/DownloadsScreen.kt` (sezione Importati · N) e azioni in `viewmodel/DownloadsViewModel.kt`.
- Verifica: `:wear:compileDebugKotlin` verde; nessuna prova su watch.

**2026-11-30 — Piano proposto.**
- Percorso principale `adb push` in `getExternalFilesDir("import")` (nessun permesso, nessun root),
  SAF come percorso utente con copia obbligatoria nell'area privata.
- Identità `localId = "local:" + SHA-256(primi 64 KiB + size)`: deduplica idempotente e coda stabile
  anche con file rinominati; nessuna deduplica contro i download (master diversi sono legittimi).
- Rimozione che tocca solo le copie dell'app; sweep all'avvio per tmp e righe orfane.
- Dipende da: piano 010 (Fase 3b), piano 011 (Kotlin 2.x) per il modulo `:wear`.
