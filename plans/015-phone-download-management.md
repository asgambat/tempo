# Plan 015 — Fase 6: gestione dei download sul telefono

**Base commit:** `develop` @ 2026-12-01 · **Categoria:** feature (UI + repository, `:app`) · **Sforzo:** S/M · **Rischio:** basso
**Stato:** IMPLEMENTATO (2026-12-01) — compila su `:app` (`tempo`), **non provato su dispositivo**

## Risposta breve

Il download di un album dal telefono funzionava ma non dava alcun segnale: il menu restava identico,
la sezione "Downloads" era vuota finché il primo brano non era **completato**, e un download fallito
o in attesa non si vedeva da nessuna parte. La Fase 6 porta l'avanzamento dove l'utente lo cerca:
un toast immediato al tap e una sezione **In corso** nella schermata Download, con percentuale,
stato e azioni *Riprova* / *Rimuovi*.

Nessuna modifica allo schema Room: la tabella `download` contiene i **completati**, lo stato vivo sta
nel `DownloadManager` di Media3 e viene letto da lì.

## 1. Problemi osservati

1. "Scarica album" non dava feedback: nessun toast, nessun indicatore; se la lista brani non arrivava
   (richiesta fallita) il tap non faceva letteralmente nulla, senza messaggio.
2. `fragment_download.xml` mostrava lo stato vuoto ("nessun download") anche con download in corso:
   la lista arrivava solo dai completati in Room.
3. Un download fallito (rete, spazio, 404) restava invisibile: nessuna riga, nessun modo di
   riprovare se non riselezionando l'album.

## 2. Scelte

| Tema | Scelta | Perché |
|---|---|---|
| Fonte dello stato | `DownloadManager.getCurrentDownloads()` | unica verità Media3; Room ha solo i completati |
| Threading | lettura su `Thread` dedicato + `Handler` sul main per il `LiveData` | `getCurrentDownloads()` è I/O bloccante; niente coroutine in `:app` (AGENTS §9) |
| Aggiornamenti | `DownloadManager.Listener` (`onDownloadChanged`/`onDownloadRemoved`) | nessun polling, nessun timer |
| Azioni | *Riprova* = `sendAddDownload` con la richiesta esistente; *Rimuovi* = `sendRemoveDownload` + delete della riga Room | riusa il percorso di download già esistente |
| UI | sezione **In corso** sopra **Scaricati** con `LinearProgressIndicator` | sta nella schermata che l'utente apre per controllare |
| Progresso sconosciuto | `percent = -1` → barra indeterminata, stato "In coda" | Media3 non conosce la dimensione finché non riceve gli header |
| Feedback al tap | toast "Download in coda: N brani" / "Impossibile leggere la lista brani" | chiude il caso "non succede nulla" senza nuove schermate |

## 3. File

**Nuovi**
- `model/DownloadProgress.kt` — riga della sezione (`mediaId`, titolo, sottotitolo, `percent`, `paused`, `failed`).
- `repository/DownloadProgressRepository.java` — listener Media3 + letture su thread, `retry`, `cancel`.
- `interfaces/DownloadProgressCallback.java` — `onDownloadRetry`/`onDownloadCancel` con default vuoti e `@Keep`.
- `ui/adapter/ActiveDownloadAdapter.java` + `res/layout/item_active_download.xml`.

**Modificati**
- `res/layout/fragment_download.xml` — nuova `active_download_sector`; "Scaricati" passa sotto di essa.
- `viewmodel/DownloadViewModel.java` — `getActiveDownloads`, `retryActiveDownload`, `cancelActiveDownload`.
- `ui/fragment/DownloadFragment.java` — adapter, osservatori, `refreshDownloadVisibility()` (lo stato vuoto
  considera anche i download in corso) e i callback.
- `ui/fragment/AlbumPageFragment.java` — toast di conferma e di errore sul tap di "Scarica album".
- `res/values/strings.xml` + `values-it` — `download_section_active`, `download_active_*`, `download_album_*`.

## 4. Verifica

- [x] `:app:compileTempoDebugJavaWithJavac` (risorse + binding inclusi) exit 0.
- [ ] Tap su "Scarica album" → toast con il numero di brani; brani visibili in *In corso* con percentuale.
- [ ] Download in corso con zero completati → niente schermata vuota, sezione *In corso* visibile.
- [ ] Download fallito (rete spenta a metà) → riga "Non riuscito" + *Riprova* che riparte.
- [ ] *Rimuovi* su una riga in corso → la riga sparisce e il file parziale viene cancellato.
- [ ] Rifinitura: la lista non "salta" quando un download passa da in corso a completato.

## 5. Limiti noti

- Se la richiesta `getAlbum` fallisce prima del tap, la `LiveData` non emette e il toast non compare:
  il caso resta silenzioso (il log ha `AlbumRepository: Request failed`). Da valutare un callback di
  errore dedicato.
- La sezione non raggruppa per album: una riga per brano, come li riporta Media3.
- Nessuna pausa per singolo brano (il servizio espone pausa globale): *Riprova* e *Rimuovi* sono le
  due azioni introdotte.
- Nessuna prova su dispositivo in questa sessione.
