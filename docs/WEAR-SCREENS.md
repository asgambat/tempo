# Wear OS — design delle schermate Compose

> **Stato: Fasi 1, 2 e 3 implementate (2026-12-01), design parzialmente applicato.** Setup (§12), Home
> (§5, con "ascoltati di recente"), Library con Artisti/Album/Cartelle/Playlist/Preferiti (§6–7),
> Ricerca (§14), Impostazioni (§15, solo Account/Info) e Player (§8) esistono in `:wear`. Scostamenti
> rispetto al design, da recuperare in Fase 4: `LazyColumn` standard invece di
> `TransformingLazyColumn`/`ScreenScaffold`, `BasicTextField` con decorazione propria (Wear Material3
> 1.6.2 non espone `TextField`), nessuna chip orizzontale (l'ordinamento album è un unico pulsante
> ciclico), impostazioni audio/spazio non ancora presenti, logout senza l'opzione "elimina anche i
> download". Nel Player: niente
> anello circolare attorno all'artwork (barra a tap + pulsanti ±10 s); le azioni secondarie sono tre
> icone (casuale, ripetizione, coda con il numero di brani centrato sotto). Architettura e vincoli: [`WEAR.md`](WEAR.md); piano esecutivo:
> [`../plans/010-wear-os-module.md`](../plans/010-wear-os-module.md).

## 1. Perimetro

Quattro schermate e una shell comune:

| Schermata | Ruolo | Profondità di navigazione |
|---|---|---|
| **Home** | punto d'ingresso: riprendi, recenti, casuale, download | top-level |
| **Library** | menu dei rami della libreria (Artisti, Album, Cartelle, Playlist, Preferiti, Ricerca) | top-level, 1 tap da Home |
| **Cartelle** | browse ad albero (`getMusicDirectory`, con le voci `children` di `getIndexes` come ripiego) con ritorno indietro | ramo di Library, profondità variabile |
| **Player** | riproduzione, seek, controlli, stato offline/ALAC | destinazione globale apribile da ovunque |

Fuori da questo documento: login/settings (§12), ricerca, liste di album/artisti (§6), import file
locali (piano [`../plans/012-wear-local-import.md`](../plans/012-wear-local-import.md)), download UI
(Fase 3) e il **tile del quadrante** ([`WEAR.md`](WEAR.md) §10, piano
[`../plans/016-wear-tile.md`](../plans/016-wear-tile.md)).

## 2. Regole dello schermo tondo

Riferimento: quadrante rotondo da ~1.4", densità variabile; il caso peggiore è **192 dp** di
larghezza (emulatori Wear e watch piccoli), il breakpoint tra piccolo e grande è **225 dp**
(linee guida Wear OS). Si progetta sul caso più stretto e si lascia che il contenuto si allarghi.

| Regola | Valore | Perché |
|---|---|---|
| Larghezza di progetto | 192 dp (test anche a 204–216 e 225+) | è il minimo supportato; a 192 dp non c'è spazio per errori |
| Margini laterali | **5,2%** della larghezza (~10 dp su 192) | percentuali, non dp fissi: su cerchi più grandi i margini scalano e il testo non viene tagliato |
| Area sacra in alto | ~32 dp per `TimeText` | gestita da `AppScaffold`/`ScreenScaffold`, non dal contenuto |
| Area sacra in basso | ~48 dp per `EdgeButton`/indicatore | il contenuto non deve finire sotto il bordo curvo |
| Touch target | **≥ 48×48 dp** (anche per icone da 24 dp) | requisito di accessibilità Wear (`WO-V2`) |
| Testo essenziale | **≥ 12 sp**; secondario ≥ 10 sp | leggibilità a colpo d'occhio (`WO-V14`) |
| Sfondo | **nero** | risparmio batteria OLED e requisito (`WO-V13`) |
| Righe di testo | titolo 1 riga, sottotitolo 1 riga, ellissi | niente paragrafi né titoli a capo su 192 dp |
| Colore | schema Material3 + dynamic color del quadrante | coerenza col sistema, nessun colore hardcoded |
| Un'azione primaria | al massimo un `EdgeButton` per schermata | sulla ghiera ogni elemento in più toglie spazio a un tap |
| Allineamento testo | **centro** per titoli, header, Player, stati vuoti/errore e setup; **sinistra** per righe di lista e campi di testo | il centro è la zona più larga del cerchio; nelle righe con artwork/numero/icona a sinistra il centro spezzerebbe la colonna |

**Mai su schermo tondo**: bottom navigation, tab bar, griglie a 2 colonne, liste orizzontali di
contenuti (le chip orizzontali sono ammesse solo per azioni secondarie), testo centrato su più righe
e lungo (i titoli brevi sono invece centrati: v. riga *Allineamento testo*). La navigazione è verticale + swipe-to-dismiss; il rotore scorre la lista.

## 3. Shell e API Compose

- **Un solo `AppScaffold`** in `MainActivity`, che contiene `SwipeDismissableNavHost` e gestisce
  `TimeText` e le transizioni tra schermate.
- **Un `ScreenScaffold` per schermata**, con `scrollState`, `TimeText` opzionale e `EdgeButton`.
- **`TransformingLazyColumn`** (non `ScalingLazyColumn`) per le liste: è il componente
  raccomandato da Wear Material3 attuale e gestisce da solo il ridimensionamento degli item verso i
  bordi curvi. `ScreenScaffold` ha un overload che accetta `TransformingLazyColumnState` e lo slot
  `edgeButton`: è la combinazione da usare.
- `rememberSwipeDismissableNavController()` + `SwipeDismissableNavHost` per la navigazione; nessun
  `NavHost` standard.
- `MediaController` connesso in `onStart` e rilasciato in `onStop` (stesso ciclo del telefono); lo
  stato del player arriva alle schermate come `PlayerUiState` immutabile.
- Artwork: `AsyncImage` (Coil, dipendenza **solo** in `:wear`) con URL e credenziali Subsonic
  equivalenti a `CustomGlideRequest.createUrl`; cache su disco condivisa con i download, nessun
  prefetch.

Se in Fase 0 la versione fissata non avesse ancora `TransformingLazyColumn`/lo slot `edgeButton`, il
fallback è `ScalingLazyColumn` + `EdgeButton` dentro un `Box` allineato in basso: cambia
l'implementazione, non il layout descritto qui.

## 4. Navigazione

```
MainActivity (AppScaffold, TimeText, un solo NavHost)
└── home (start)
    ├── library ──┬── artists ── albums ── album/{id} ── player
    │             ├── albums ─── album/{id}
    │             ├── folders ── folder/{id} ── folder/{id} …   (ricorsivo)
    │             ├── playlists ─ playlist/{id}
    │             ├── favorites
    │             ├── downloads ── download/{albumId} ── manage
    │             └── search
    ├── settings ── settings/{audio,download,account,companion,about}
    └── player   (apribile anche da notifica/ongoing activity)
```

- Lo swipe verso il basso/indietro è il "back" su tutte le destinazioni tranne `home`.
- In `Cartelle` un chip **"Su"** come primo item rende esplicito il ritorno quando la gerarchia è
  profonda (lo swipe da solo non basta a capire dove si è).
- Il `Player` è una destinazione normale: si apre da Home, da una lista o dall'ongoing activity, e
  lo swipe riporta da dove si è arrivati.

## 5. Home

```
        ╭───────────────────╮
        │      12:41        │  TimeText (sistema)
        │  Buonasera        │  title
        │ ┌───────────────┐ │
        │ │ ▶ Riprendi    │ │  card 64 dp, artwork 40
        │ │   Album · ... │ │
        │ └───────────────┘ │
        │ Recenti           │  section label 12 sp
        │ ┌───────────────┐ │
        │ │ [art] Album A │ │
        │ └───────────────┘ │
        │ ┌───────────────┐ │
        │ │ [art] Album B │ │
        │ └───────────────┘ │
        │ ╭─────────────╮   │
        │ │  Libreria   │   │  EdgeButton (azione primaria)
        │ ╰─────────────╯   │
        ╰───────────────────╯
```

**Contenuto, in ordine**
1. Saluto contestuale ("Buongiorno"/"Buonasera", 1 riga) — non un titolo grande: il `TimeText` è già
   l'elemento più alto.
2. **Riprendi** (`Card` 64 dp): ultimo brano/album in coda, artwork 40 dp, titolo, "Artista · 12 di
   34". Tap = riprendi; tap lungo non previsto.
3. **Recenti**: 3–4 card album (artwork 40, titolo, anno). Tap = dettaglio album.
4. **Scorciatoie**: una riga di chip (`Casuale`, `Locale`, `Cerca`) — al massimo 3, ognuna con
   icona 20 dp e label 12 sp, altezza 48 dp.
5. **EdgeButton "Libreria"**: apre il menu della libreria.

**Stati**

| Stato | Cosa vede l'utente |
|---|---|
| Primo avvio / server non configurato | card "Configura il server" → Settings/Login |
| Caricamento | 3 card placeholder (altezza 64 dp, nessun testo) |
| Offline con download | "Riprendi" e "Scaricati" dalla libreria locale, chip remote disabilitate con label "Offline" |
| Offline senza download | card "Nessun download" + azione "Riprova" |
| Server irraggiungibile | card errore con "Riprova" (nessuno spinner infinito) |
| Coda vuota | "Riprendi" assente, resta Recenti |

## 6. Library

Il ramo Library è **menu + quattro elenchi** che condividono gli stessi componenti: Artisti, Album
(con dettaglio), Cartelle (§7) e Preferiti. Playlist e Ricerca riusano gli stessi componenti e non
hanno bisogno di un design separato.

### 6.1 Menu

Menu, non contenuto: 6 righe da 52 dp, icona 24 dp, label 14 sp, chevron opzionale.

```
        ╭───────────────────╮
        │  Libreria         │
        │ ♪ Artisti      ›  │
        │ ▤ Album        ›  │
        │ ▸ Cartelle     ›  │
        │ ☰ Playlist     ›  │
        │ ★ Preferiti    ›  │
        │ ⤓ Download     ›  │  → schermata Locale (§13)
        ╰───────────────────╯
```

- **Cerca e Impostazioni non sono qui**: vivono solo a livello Home (le stesse voci nella Library
  sarebbero una seconda copia degli stessi accessi). La ricerca resta raggiungibile dalla Home e
  dalla scorciatoia del tile.
- `TransformingLazyColumn` con `contentPadding` dal `ScreenScaffold`; 6 item non stanno tutti a 192 dp
  (6×52 = 312 dp), quindi la lista scorre: è normale e il `ScrollIndicator` segnala la posizione.
- Ogni riga è cliccabile per intero (48 dp di altezza minima garantita dalla `Card`), con
  `contentDescription` che include il nome del ramo.
- Le voci che richiedono rete restano visibili ma mostrano "Offline" quando non c'è connessione;
  `Preferiti` e `Cartelle` possono mostrare solo ciò che è in cache/download.

### 6.2 Artisti

Elenco alfabetico **senza indice laterale**: 26 target da 12 dp sul bordo di un cerchio da 192 dp non
sono toccabili in modo affidabile, e un selettore di lettere a schermo intero costa un tap in più per
ogni artista. Si usano header di iniziale + rotore.

```
        ╭───────────────────╮
        │  Artisti          │
        │  A                │  10 sp, secondario
        │ ╭───────────────╮ │
        │ │ (A) Aphex     │ │  52 dp, avatar 32
        │ │ (A) Air       │ │
        │ ╰───────────────╯ │
        │  B                │
        │ │ (B) Boards    │ │
        ╰───────────────────╯
```

- Fonte: `getIndexes` (artisti già raggruppati per iniziale), con `getArtists` come fallback se il
  server non valorizza `indexes`. Una sola chiamata, tenuta in memoria finché si resta nel ramo.
- Riga `ArtistRow` 52 dp: **avatar circolare 32 dp con l'iniziale** (gli artisti Subsonic non hanno
  copertina), nome 14 sp su una riga. L'avatar evita il buco visivo di una lista di sole scritte.
- Header `SectionHeader` per iniziale; gli artisti senza iniziale finiscono sotto `#`.
- Tap → album dell'artista (`getArtist`), stessa riga album di §6.3 ma senza chip di ordinamento.
- Librerie grandi: la lista è lazy e il payload unico è inevitabile (Subsonic non pagina gli
  artisti); il costo è una richiesta, non N richieste. Non si ricarica al ritorno.
- La ricerca alfabetica è la voce `Cerca`, non un indice dentro questa schermata.

### 6.3 Album

```
        ╭───────────────────╮
        │  Album            │
        │ (Recenti) (A-Z) … │  chip 48 dp, scroll orizzontale
        │ ╭───────────────╮ │
        │ │ [art] OK      │ │  64 dp, artwork 40
        │ │ Kid A · 2000  │ │
        │ ╰───────────────╯ │
        │ ╭───────────────╮ │
        │ │ [art] Vespertine│
        │ ╰───────────────╯ │
        │   Carica altri    │  52 dp, item finale
        ╰───────────────────╯
```

- Chip di ordinamento in una `Row` orizzontalmente scrollabile: **Recenti** (default), **A-Z**,
  **Casuale**. La scelta è persistita in preferenze e ripristinata alla riapertura.
- Fonte: `getAlbumList2` con `type=newest|alphabeticalByName|random`, `size=50`.
- **Paginazione esplicita**: item finale "Carica altri" con spinner durante la richiesta. Niente
  autoload allo scroll: sul rotore produrrebbe raffiche di richieste e consumo di batteria senza che
  l'utente veda altro che la fine della lista.
- Riga `AlbumRow` 64 dp: artwork circolare 40 (o quadrato arrotondato se la copertina è quadrata:
  stessa scelta del Player), titolo 14 sp, sottotitolo "Artista · anno" 12 sp, 1 riga con ellissi.
- Tap → dettaglio album (§6.4).

### 6.4 Dettaglio album

```
        ╭───────────────────╮
        │    ╭───────╮      │
        │   │ artwork │     │  96 dp
        │    ╰───────╯      │
        │   Kid A           │  16 sp, 1 riga
        │ Radiohead · 2000  │  12 sp
        │ (⇄) (⤓) (★)       │  chip: casuale, scarica, preferito
        │  01 EIIRP   4:36  │  52 dp
        │  02 Kid A   4:44  │
        │ ╭─────────────╮   │
        │ │  Riproduci  │   │  EdgeButton
        │ ╰─────────────╯   │
        ╰───────────────────╯
```

- Header: artwork 96 dp, titolo 16 sp, "Artista · anno · N brani" 12 sp.
- Chip sotto l'header: **Casuale** (coda mescolata), **Scarica/Scaricato** (album intero, con spazio
  stimato), **Preferito** (toggle dell'album).
- **`EdgeButton` "Riproduci"**: coda = album in ordine, dall'inizio.
- Brani: `TrackRow` 52 dp con numero, titolo, durata, icona "scaricato" e indicatore "in
  riproduzione" sul brano corrente. Tap = coda album a partire dall'indice toccato; **sostituisce**
  la coda ("aggiungi alla coda" è fuori dalla v1, quindi non serve un menu contestuale).
- Album multi-disco: separatore 10 sp "Disco 2" quando cambia `discNumber`.
- **Niente long-press**: le azioni di album stanno nelle chip qui, quelle del singolo brano stanno
  nel Player (chip preferito/download). Una sola regola per tutta l'app: su 192 dp i menu contestuali
  nascosti non si scoprono e rubano spazio al titolo.

### 6.5 Preferiti

Una sola lista con tre sezioni, nell'ordine **Brani → Album → Artisti**, con le sezioni vuote
nascoste. Niente tab: su schermo tondo le tab bar non esistono.

- Fonte: `getStarred2` (brani, album, artisti in una risposta).
- `EdgeButton` **"Riproduci tutto"** (solo sezione brani non vuota) → coda = brani preferiti.
- Righe: `TrackRow`, `AlbumRow`, `ArtistRow` riusate senza varianti.
- Cache: l'ultima risposta buona resta in memoria e nella cache HTTP; offline si mostra con il chip
  "Offline".
- **Modifica offline disabilitata**: "Connettiti per modificare i preferiti". Una coda di scritture
  offline è materia di una fase successiva, non della v1.
- Vuoto: `EmptyState` "Nessun preferito" + "Aggiungi brani dal Player".

### 6.6 Regole comuni agli elenchi

| Aspetto | Regola |
|---|---|
| Caricamento iniziale | 4 skeleton della riga corrispondente, nessuno spinner a schermo intero |
| Cache-first | se esiste una risposta precedente si mostra subito, il refresh avviene in background senza flicker |
| Errore | `ErrorCard` con "Riprova"; se c'è cache, la cache resta visibile e l'errore è un banner |
| Offline | chip "Offline", voci che richiedono rete disabilitate, Download sempre raggiungibile |
| Ritorno indietro | posizione di scroll e chip di ordinamento ripristinate (`rememberSaveable` per route) |
| Paginazione | solo Album, esplicita ("Carica altri") |
| Pull-to-refresh | assente: il refresh è automatico all'ingresso e manuale da Impostazioni |

| Schermata | Endpoint | Payload | Cache |
|---|---|---|---|
| Artisti | `getIndexes` (fallback `getArtists`) | intera libreria | memoria |
| Album | `getAlbumList2` | 50 per pagina | memoria + HTTP |
| Album di un artista | `getArtist` | album dell'artista | memoria |
| Dettaglio album | `getAlbum` | album + brani | memoria |
| Preferiti | `getStarred2` | tutti i preferiti | memoria + HTTP |

### 6.7 Schizzo Compose (non compilato)

```kotlin
// AlbumListScreen.kt — chip di ordinamento + paginazione esplicita
@Composable
fun AlbumListScreen(state: AlbumListUiState, actions: AlbumListActions) {
    val listState = rememberTransformingLazyColumnState()
    ScreenScaffold(scrollState = listState) { padding ->
        TransformingLazyColumn(state = listState, contentPadding = padding) {
            item {
                Row(Modifier.horizontalScroll(rememberScrollState())) {
                    FilterChip(
                        selected = state.sort == AlbumSort.Recent,
                        onClick = { actions.setSort(AlbumSort.Recent) },
                        label = { Text("Recenti") },
                    )
                    FilterChip(
                        selected = state.sort == AlbumSort.Alphabetical,
                        onClick = { actions.setSort(AlbumSort.Alphabetical) },
                        label = { Text("A-Z") },
                    )
                }
            }
            items(state.albums) { album ->
                AlbumRow(album, onClick = { actions.openAlbum(album.id) })
            }
            if (state.canLoadMore) {
                item { LoadMoreRow(loading = state.loadingMore, onClick = actions::loadMore) }
            }
        }
    }
}
```

## 7. Cartelle

Ramo ricorsivo: ogni cartella è una destinazione `folder/{id}` con `folderId` opzionale (null =
radice). La lista mostra prima le sottocartelle, poi i brani, nell'ordine del server.

```
        ╭───────────────────╮
        │  …/Rock/2020      │  caption 10 sp, ultimi 2 segmenti
        │  Rock 2020        │  title 16 sp, 1 riga
        │ ┌───────────────┐ │
        │ │ ▸ Alternative │ │  cartella 52 dp
        │ │ ▸ Live        │ │
        │ └───────────────┘ │
        │ ┌───────────────┐ │
        │ │ 01 Intro  3:12│ │  brano 52 dp
        │ │ 02 Song   4:05│ │
        │ └───────────────┘ │
        │ ╭─────────────╮   │
        │ │  Su         │   │  EdgeButton, solo fuori dalla radice
        │ ╰─────────────╯   │
        ╰───────────────────╯
```

- **Percorso**: una sola riga, 10 sp, con gli ultimi due segmenti preceduti da `…/`. Il percorso
  completo non è mostrato: su 192 dp non ci sta e non serve.
- **Cartella**: icona `Folder` 24 dp + nome 14 sp, 1 riga con ellissi; tap = push di `folder/{id}`.
- **Brano**: numero (o icona `Play` se manca il numero) + titolo 14 sp 1 riga + durata 10 sp a destra.
  Tap = riproduzione con la cartella corrente come coda, a partire dal brano toccato.
- **"Su"** (`EdgeButton` secondario, presente solo se non si è alla radice): risale di un livello.
  Lo swipe-to-dismiss fa la stessa cosa, ma il chip rende l'azione scopribile.
- **Stati**: cartella vuota → "Cartella vuota"; errore `getMusicDirectory` → card con "Riprova" e il
  chip "Su" sempre disponibile; nome troppo lungo → ellissi, mai testo a capo.
- **Rotore**: scorre la lista (gestito da `TransformingLazyColumn`); nessun gesto custom per il
  rotore, così non si rompe l'accessibilità.

## 8. Player

Schermata con `EdgeButton` play/pause fisso: i controlli primari non devono mai richiedere uno
scroll. Il resto scorre.

```
        ╭───────────────────╮
        │      12:41        │
        │    ╭─────────╮    │
        │   │  artwork  │   │  112 dp su 192, ~144 su 225
        │   │    ⟳      │   │  anello di progresso 3 dp
        │    ╰─────────╯    │
        │   Titolo brano    │  16 sp, 1 riga
        │   Artista · FLAC  │  12 sp, 1 riga
        │   1:12 ──── 4:05  │  10 sp + barra sottile
        │  [⤨] [★] [⤓] [≡]  │  chip azioni secondarie
        │ ╭───────────────╮ │
        │ │   ⏸ / ▶       │ │  EdgeButton 56 dp
        │ ╰───────────────╯ │
        ╰───────────────────╯
```

**Gerarchia**
1. **Artwork circolare** (`clip(CircleShape)`), `fillMaxWidth(0.58f)`: 112 dp a 192, 131 a 225.
   L'anello di progresso è disegnato con `Canvas` attorno all'artwork (stroke 3 dp), così non ruba
   altezza; durante il buffering l'anello è indeterminato.
2. **Titolo** 16 sp, 1 riga, ellissi; `semantics { heading() }`.
3. **Artista · formato** 12 sp: "Artista · FLAC 44/16" oppure "Artista · Offline".
4. **Tempi** 10 sp (trascorso / totale) + barra lineare sottile; tap sulla barra = **modalità seek**
   (§8.2).
5. **Chip secondarie** (48 dp, icona 20): shuffle, preferito, download/scaricato, coda. Stato attivo
   con `IconToggleButton` e colore primario.
6. **EdgeButton play/pause** 56 dp: `Play`/`Pause`, con `CircularProgressIndicator` al posto
   dell'icona durante il buffering.

### 8.1 Prev/next

Non c'è spazio per cinque controlli in una riga. La `EdgeButton` è play/pause al centro, con due
`IconButton` da 48 dp affiancati (prev/next) nella stessa area inferiore: 48 + 8 + 56 + 8 + 48 = 168 dp,
ci sta anche a 192. Se la versione di Wear M3 non permette tre elementi nello slot `edgeButton`,
prev/next diventano chip nella lista e la EdgeButton resta play/pause.

> **Implementato (2026-12-01):** niente `EdgeButton`; riga unica a piena larghezza con
> prev/play-pausa/next (`TextButton` da 52 dp, quindi non si può restringere la riga senza
> sovrapporre), riga ±10 s e riga con le tre icone azione. I glifi prev/next sono spostati di 8 dp
> verso il centro perché sul bordo curvo del quadrante la barra verticale veniva tagliata. Casuale e
> ripetizione sono `IconToggleButton` (attivo = contenitore primario, spento = tonale: lo stato si
> legge a colpo d'occhio), la coda è un `TextButton` con il numero di brani centrato sotto l'icona.
> La copertina ha i **due comandi volume** (basso a sinistra, alto a destra): la dimensione
> dell'artwork è calcolata sulla larghezza disponibile meno i due pulsanti (e scalata all'85%),
> così la riga non sborda né a 192 né a 227 dp. Il **tile non ha volume**: una riga in più non ci
> sta (vedi §10). Artista e album sono su una sola riga (`artista - album`) con marquee che si ferma
> **3 secondi** a ogni estremo; i tre controlli (54 dp) stanno **sopra** la barra, che è al 70% della
> larghezza e centrata per non finire nella parte curva del quadrante.

### 8.2 Seek

La barra di progresso è troppo sottile per essere trascinata col dito su 1.4". Il tap
apre una **modalità seek** nella stessa destinazione: artwork ridotto, tempo grande al centro
(`+00:15`/`-00:15`), `Slider` Wear a tutta larghezza; il rotore regola il valore a passi di 5 s e il
rilascio applica `seekTo`. "Annulla" riporta al player senza seek. In alternativa, se `Slider` non è
disponibile nella versione fissata, il rotore agisce direttamente sul tempo con `rotaryScrollable`
(passi di 5 s) e il tap conferma.

### 8.3 Stati

| Stato | UI |
|---|---|
| Nessun brano | artwork segnaposto, titolo "Nessuna riproduzione", EdgeButton disabilitata |
| Buffering | anello indeterminato attorno all'artwork, icona EdgeButton sostituita dallo spinner |
| Offline, brano scaricato | label "Offline", nessuna chiamata di rete, seek e controlli attivi |
| Offline, brano non scaricato | card "Non disponibile offline" + "Vai ai download" |
| ALAC non supportato | card "Formato non supportato (ALAC)" + "Riprova con un altro brano"; nessun crash |
| Errore di rete in streaming | card con "Riprova" e "Scarica"; la coda resta |
| Download in corso del brano corrente | chip download con avanzamento e percentuale |

### 8.4 La coda

Una sola coda attiva, ordinata, con indice corrente e posizione. Non esistono più code o "aggiungi
alla coda" nella v1: su 192 dp non c'è spazio per un menu che lo renda scopribile, e una seconda
coda moltiplicherebbe gli stati da riconciliare con i download.

```
        ╭───────────────────╮
        │  Coda · 12 brani  │
        │ ▶ 03 Kid A  4:44  │  corrente, colore primario
        │   04 Treefingers  │
        │   05 Optimistic   │
        ╰───────────────────╯
```

**Da dove nasce**

| Azione | Coda risultante |
|---|---|
| Album → "Riproduci" | album in ordine, indice 0 |
| Album → "Casuale" | album permutato, indice 0 |
| Tap su un brano di un album o di una cartella | la lista intera, indice = brano toccato |
| Preferiti → "Riproduci tutto" | brani preferiti in ordine |
| Ripresa all'avvio | coda salvata, indice e posizione salvati, **in pausa** |

**Regole**

- **Cap 100 brani**, lo stesso limite del telefono (`PLAYABLE_MEDIA_LIMIT`): oltre, la coda viene
  troncata e compare "Coda limitata a 100 brani". Per le cartelle grandi il taglio parte dal brano
  toccato, come fa `limitPlayableMedia` con la posizione.
- **Shuffle** = `ExoPlayer.setShuffleModeEnabled(true)`: Media3 permuta internamente mantenendo
  l'ordine originale, quindi "previous" e disattivazione dello shuffle restano coerenti. Il flag è
  persistito; la permutazione no (al riavvio può cambiare, documentato).
- **Repeat** ciclico OFF → ALL → ONE con una chip; default OFF. Con coda di un solo brano, ONE e ALL
  coincidono.
- **Coda visibile** (chip "coda" nel Player): lista con il brano corrente evidenziato, tap per
  saltare; riordino e rimozione passano dalla modalità **Modifica** (v. sotto), non da gesti nascosti.
- **Fine coda**: con repeat OFF il player resta in pausa sull'ultimo brano (non torna all'inizio, non
  chiude il servizio immediatamente).

#### 8.4.1 Modifica della coda

Il player resta la schermata principale; la coda si apre col chip e si modifica solo dopo aver scelto
"Modifica". Nessun drag-and-drop: su 192 dp un handle da 48 dp si sovrappone al rotore e allo scroll,
e un gesto distruttivo non dichiarato è peggio di due tap espliciti.

```
        ╭───────────────────╮
        │  Coda · 12   Fine │  pill a destra
        │ ▶ 03 Kid A        │
        │   4:44  ↑   ↓   ✕ │  riga 72 dp in modifica
        │   04 Treefingers  │
        │   3:31  ↑   ↓   ✕ │
        │   05 Optimistic   │
        ╰───────────────────╯
```

| Azione | Comportamento |
|---|---|
| Pill **Modifica** | appare solo con almeno 2 brani; sostituisce il tap-per-saltare con i controlli |
| **↑ / ↓** | `MediaController.moveMediaItem(from, to)`; primo rigo senza ↑, ultimo senza ↓; il brano in riproduzione continua senza interruzioni |
| **✕** | `removeMediaItem(index)`; se era il corrente parte il successivo, se era l'ultimo resta il precedente in pausa |
| **Annulla** | chip per 5 s dopo una rimozione: reinserisce l'item nella posizione originale (`addMediaItem(index, item)`); una nuova modifica sostituisce l'undo |
| **Svuota** | solo in modifica, con conferma: rimuove i brani **successivi** al corrente, che continua |
| Tap su un rigo in modifica | nessun salto: si modificano solo i controlli |
| Tap su un rigo fuori modifica | salta al brano |

**Vincoli**

- **Shuffle attivo = modifica disabilitata**: Media3 tiene l'ordine originale e una permutazione
  separata, quindi spostare un rigo mostrato non corrisponderebbe all'ordine reale. La schermata
  mostra "Disattiva casuale per riordinare" con l'azione che spegne lo shuffle; nessun ordine
  parallelo inventato dal client.
- **Cap invariato**: si può solo rimuovere e spostare, non aggiungere; la coda resta ≤ 100 brani.
- **Il brano corrente è spostabile e rimovibile**: la riproduzione non si interrompe per uno
  spostamento; per una rimozione vale la regola della tabella.
- **I download non c'entrano**: rimuovere un brano dalla coda non cancella il file scaricato né
  annulla un download in corso (sono entità separate, §13).
- **Persistenza**: ogni modifica aggiorna la coda in Room con debounce 5 s; al riavvio si riprende
  dallo stesso ordine. Nessuna chiamata `savePlayQueue` al server nella v1 (era rimandata al
  companion, piano 014): il server non vede l'ordine del watch.
- **Coda vuota**: dopo l'ultima rimozione la schermata mostra "Coda vuota" con "Vai alla libreria"
  e il servizio si ferma; nessun player fantasma nella Home.
- **Accessibilità**: ogni rigo espone le azioni custom TalkBack "Sposta su", "Sposta giù", "Rimuovi"
  anche fuori dalla modalità Modifica; i bottoni hanno 36 dp visivi ma area di tocco 48 dp.
- **Code lunghe**: `LazyColumn` normale, nessun calcolo dell'indice a ogni frame; il salto all'indice
  corrente avviene solo all'apertura.

### 8.5 Sorgente audio: prima il locale, poi il remoto

Ogni `QueueItem` porta la sua sorgente, risolta **una volta** al momento della preparazione:

| Tipo | Come si riconosce | Come si riproduce |
|---|---|---|
| `Downloaded` | riga in `DownloadEntity` per `mediaId` | `CacheDataSource` sulla cache download |
| `Imported` | riga in `LocalFileEntity` (file via `adb`/SAF) | `file://` |
| `Remote` | nessuna riga locale | URL `/rest/stream` con parametri, **file originale**, nessuna transcodifica (Q7) |

- Due cache separate, come da Media3: una per i **download** (evictor LRU, tetto 8 GB) e una per lo
  **streaming** (256 MB). Un `SimpleCache` per directory per processo: non condividerle.
- La chiave del download è `mediaId` + `serverId`: cambiando server i download restano orfani
  (v. §12.9), non vengono riassegnati per errore.
- Il controllo locale avviene anche **prima** di mostrare il Player: se il brano è scaricato, l'icona
  "Offline" compare subito e nessuna richiesta parte.

### 8.6 Offline durante la riproduzione

- **Item remoto in coda quando si è offline**: il player si ferma su quell'item, card "Non
  disponibile offline" e chip **"Salta al prossimo disponibile"** (cerca solo in avanti, non in
  loop). Non si salta da soli: attraversare in silenzio venti brani non scaricati è peggio di una
  schermata che spiega il problema.
- **Rete che cade a metà brano**: un retry dopo 3 s, poi pausa con posizione conservata, card
  "Connessione persa" e "Riprova". Se il brano era in corso di download, la cache parziale permette
  di riprendere dall'ultimo chunk.
- **Batteria**: `setWakeMode(C.WAKE_MODE_NETWORK)` solo quando l'item corrente è remoto;
  `WAKE_MODE_LOCAL` per download e file importati. Precaricamento massimo 3 brani, non 15.
- **Bluetooth**: `handleAudioBecomingNoisy` → pausa alla disconnessione. La riconnessione **non**
  riavvia la riproduzione: si riprende dal Player o dall'ongoing, come da convenzione Wear.
- **Audio focus**: perdita transitoria → pausa e ripresa automatica gestita dal player; perdita
  permanente → pausa; ducking per le notifiche.
- **ALAC**: errore di decodifica → card "Formato non supportato" + "Salta", mai un crash.

### 8.7 Persistenza e ripresa

Parità col telefono nella forma, non nel comportamento:

| Dato | Dove | Note |
|---|---|---|
| coda ordinata | Room `QueueEntity` (`trackOrder`, `lastPlay`, `playingChanged`, `streamId`) | stessa forma di `Queue` del telefono |
| indice corrente, posizione (ms), shuffle, repeat | Room, riga di stato del player | aggiornati con debounce **2 s** durante la riproduzione |
| download e import | Room (`DownloadEntity`, `LocalFileEntity`) | la coda referenzia solo `mediaId` + `serverId` |

- Scritture su transizione, pausa e stop (debounce 2 s): niente scritture a ogni tick del progresso,
  che su un watch si sentono in batteria e durata della flash.
- **Ripristino in pausa**, non in autoplay: all'avvio il Player mostra brano e posizione, l'utente
  riprende. Un watch che parte a suonare da solo è ostile.
- Se l'item salvato non esiste più (download rimosso, server cambiato), si riparte dal primo item
  disponibile con un avviso, senza coda vuota.
- **`savePlayQueue`/`getPlayQueue` al server: fuori dalla v1.** Il telefono sincronizza la coda
  server-side; due client che scrivono la stessa play queue si sovrascriverebbero a vicenda. La
  sincronizzazione è materia del companion (Fase 5), non del player watch.
- **Servizio in background**: pausa prolungata (> 5 min) → stop del foreground service, notifica
  dismissibile, coda in Room; alla ripresa si ricostruisce il player dallo stato salvato.

### 8.8 Eventi di ascolto

- **Online**: `scrobble` a inizio brano (`submission=false`) e con soglia di metà brano o 4 minuti
  (`submission=true`), come fa il telefono; `playCount` e "recenti" locali aggiornati in Room.
- **Offline**: nessuno scrobble nella v1 e nessuna coda di eventi da inviare dopo. È un limite
  dichiarato: il "recenti" locale funziona, le statistiche del server no. Una coda di scrobble
  offline è un lavoro a sé (deduplica, tetto, ordine) e non serve a far funzionare il player.

### 8.9 Stati e transizioni

| Stato | Entra quando | Esce verso | Cosa resta |
|---|---|---|---|
| `Idle` | nessuna coda | `Buffering` al primo play | nulla |
| `Buffering` | preparazione di un item | `Playing` / `Error`; dopo 10 s mostra "Rete lenta" + Annulla | coda, indice, posizione |
| `Playing` | player pronto e in play | `Paused`, `Ended`, `Error` | posizione aggiornata (debounce 2 s) |
| `Paused` | pausa utente, focus, BT, chiamata | `Playing` | posizione e coda |
| `Ended` | fine coda con repeat OFF | `Paused` sull'ultimo brano | posizione a fine brano |
| `UnavailableOffline` | item remoto senza rete | `Buffering` dopo "Salta" o download | indice invariato finché non si salta |
| `Error` | rete, decodifica, file corrotto | `Buffering` con Riprova, o `Salta` | posizione conservata |

## 9. Componenti condivisi (`ui/components/`)

| Componente | Specifica | Usato da |
|---|---|---|
| `TrackRow` | variante **indexed** 52 dp (numero 20 dp, titolo 14 sp 1 riga, durata 10 sp) e **detailed** 64 dp (titolo + artista 12 sp); slot "scaricato" (14 dp) e "in riproduzione" | album, Preferiti, Cartelle, Coda, Playlist, Ricerca |
| `QueueEditRow` | 72 dp in modalità Modifica: titolo 1 riga + tre azioni 36 dp (↑ ↓ ✕) con area 48 dp; variante normale 52 dp | Coda |
| `PlaylistRow` | 52 dp; avatar circolare a nota 32 dp, nome 14 sp, "N brani · durata" 12 sp | Playlist |
| `SearchField` | 48 dp; `TextField` a tutta larghezza + chip microfono 40 dp, placeholder "Artisti, album, brani" | Ricerca |
| `RecentSearchChip` | chip 40 dp con la query, massimo 5 visibili | Ricerca |
| `SettingsRow` | 52 dp; label 14 sp, valore 12 sp o chevron a destra; `enabled` per le righe informative | Impostazioni |
| `SettingsToggleRow` | 52 dp; label + `Switch`, stato letto da TalkBack | Impostazioni |
| `CompanionStatusRow` | 52 dp; icona di stato + testo + eventuale azione | Impostazioni |
| `AlbumRow` | 64 dp; artwork 40 dp, titolo 14 sp, "Artista · anno" 12 sp, 1 riga | Album, Preferiti, Home, artista |
| `ArtistRow` | 52 dp; avatar circolare 32 dp con iniziale, nome 14 sp, 1 riga | Artisti, Preferiti |
| `FolderRow` | 52 dp; icona `Folder` 24 dp, nome 14 sp, chevron | Cartelle |
| `SectionHeader` | 10–12 sp, colore secondario, 8 dp sopra; `heading()` per l'accessibilità | Artisti, Preferiti, album multi-disco |
| `SortChips` | riga di `FilterChip` 48 dp, scroll orizzontale, `selectableGroup` | Album, Preferiti |
| `EmptyState` | icona 32 dp + testo 14 sp (max 3 righe) + eventuale chip azione | tutti gli elenchi |
| `ErrorCard` | messaggio 12 sp + "Riprova"; se c'è cache diventa un banner | tutti gli elenchi |
| `OfflineBanner` | chip neutro "Offline" 32 dp, non un errore rosso | tutti gli elenchi |
| `LoadingList` | 4 placeholder della riga corrispondente, nessun testo, fade | tutti gli elenchi |
| `LoadMoreRow` | 52 dp, "Carica altri" + spinner locale | Album |
| `ArtworkCircle` | `AsyncImage` + `clip(CircleShape)`, 40/96/112 dp secondo il contesto | righe, dettaglio, Player |
| `StepDots` | 4 pallini 6 dp, uno pieno | Setup |

**Stato dei dati** (unico per tutti gli elenchi, in `:wear` le sealed class sono ammesse):

```kotlin
sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Content<T>(val items: List<T>, val fromCache: Boolean = false) : UiState<T>
    data class Empty(val message: String) : UiState<Nothing>
    data class Error(val kind: ErrorKind, val cached: List<Any> = emptyList()) : UiState<Nothing>
}
```

Regole dei componenti: `Modifier` come primo parametro opzionale, colori e tipografia da
`MaterialTheme`, nessuna logica di rete, nessun testo hardcoded (stringhe da `strings.xml`), nessuna
altezza fissa che impedisca il font scaling (`heightIn(min = …)` invece di `height(…)`).

## 10. Accessibilità e input non tattile

- **Font scaling**: niente altezze fisse con testo dentro (minimo 52 dp ma con `heightIn(min=)`), test
  a 1,3× e 2×; i titoli restano a 1 riga con ellissi, i sottotitoli possono sparire se non c'è spazio.
- **Contenuti decorativi** (artwork, icone di stato) con `contentDescription = null`; i pulsanti
  icona hanno `contentDescription` da `strings.xml` ("Riproduci", "Brano successivo", …).
- **Progresso**: `semantics { progressBarRangeInfo = ProgressBarRangeInfo(current, 0f..duration) }`.
- **Rotore**: nessun `rotaryScrollable` custom tranne la modalità seek, così la lista resta
  accessibile; `TransformingLazyColumn` gestisce già il rotore.
- **Contrasto**: testo secondario almeno `onSurfaceVariant`; niente grigio su nero sotto il 60% di
  opacità.
- **Voice**: le schermate sono una lista di elementi con label leggibili; la ricerca vocale è un
  `VoiceAction` in Fase 1, non in questo perimetro.

## 11. Schizzi Compose (non compilati)

Solo per fissare struttura e responsabilità; le versioni delle API si confermano in Fase 0. Nessun
file di questo tipo esiste ancora nel repo.

```kotlin
// MainActivity.kt — shell unica
@Composable
fun WearApp(navController: NavHostController = rememberSwipeDismissableNavController()) {
    AppScaffold {
        SwipeDismissableNavHost(navController, startDestination = "home") {
            composable("home") { HomeScreen(onOpenLibrary = { navController.navigate("library") }) }
            composable("library") { LibraryScreen(onOpen = { navController.navigate(it) }) }
            composable("folders?folderId={folderId}", arguments = listOf(navArgument("folderId") {
                type = NavType.StringType; nullable = true; defaultValue = null
            })) { FolderScreen(onOpenFolder = { navController.navigate("folders?folderId=$it") }) }
            composable("player") { PlayerScreen() }
        }
    }
}
```

```kotlin
// HomeScreen.kt
@Composable
fun HomeScreen(state: HomeUiState, onOpenLibrary: () -> Unit) {
    val listState = rememberTransformingLazyColumnState()
    ScreenScaffold(
        scrollState = listState,
        edgeButton = { Button(onClick = onOpenLibrary) { Text("Libreria") } },
    ) { padding ->
        TransformingLazyColumn(state = listState, contentPadding = padding,
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item { Text("Buonasera", style = MaterialTheme.typography.titleMedium) }
            state.resume?.let { item { ResumeCard(it) } }
            item { SectionHeader("Recenti") }
            items(state.recent) { AlbumRow(it) }
            item { QuickChips() }
        }
    }
}
```

```kotlin
// FolderScreen.kt — il percorso è una lista di segmenti, non una stringa
@Composable
fun FolderScreen(state: FolderUiState, onUp: () -> Unit, onOpen: (String) -> Unit,
                 onPlay: (Int) -> Unit) {
    val listState = rememberTransformingLazyColumnState()
    ScreenScaffold(
        scrollState = listState,
        edgeButton = if (state.canGoUp) ({ Button(onClick = onUp) { Text("Su") } }) else null,
    ) { padding ->
        TransformingLazyColumn(state = listState, contentPadding = padding) {
            item {
                Column {
                    Text(state.breadcrumb, style = MaterialTheme.typography.labelSmall,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(state.name, style = MaterialTheme.typography.titleMedium, maxLines = 1)
                }
            }
            items(state.folders) { FolderRow(it, onClick = { onOpen(it.id) }) }
            itemsIndexed(state.songs) { index, song -> TrackRow(song, index, onPlay) }
        }
    }
}
```

```kotlin
// PlayerScreen.kt — play/pause fuori dallo scroll
@Composable
fun PlayerScreen(state: PlayerUiState, controller: PlayerController) {
    val listState = rememberTransformingLazyColumnState()
    ScreenScaffold(
        scrollState = listState,
        edgeButton = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = controller::previous, enabled = state.hasPrevious) {
                    Icon(Icons.Rounded.SkipPrevious, contentDescription = "Precedente")
                }
                FilledIconButton(onClick = controller::toggle, modifier = Modifier.size(56.dp)) {
                    if (state.buffering) CircularProgressIndicator(Modifier.size(24.dp))
                    else Icon(if (state.playing) Icons.Rounded.Pause else Icons.Rounded.Play, "Play")
                }
                IconButton(onClick = controller::next, enabled = state.hasNext) {
                    Icon(Icons.Rounded.SkipNext, contentDescription = "Successivo")
                }
            }
        },
    ) { padding ->
        TransformingLazyColumn(state = listState, contentPadding = padding,
            horizontalAlignment = Alignment.CenterHorizontally) {
            item { ArtworkCircle(state.artworkUrl, progress = state.progress, size = 112.dp) }
            item { Text(state.title, maxLines = 1, overflow = TextOverflow.Ellipsis) }
            item { Text(state.subtitle, maxLines = 1, overflow = TextOverflow.Ellipsis) }
            item { ProgressRow(state) }
            item { SecondaryChips(state) }
        }
    }
}
```

## 12. Login e configurazione del server

### 12.1 Quando si entra nel flusso

| Situazione | Schermata iniziale | Note |
|---|---|---|
| Primo avvio, nessun account | `setup` | non c'è nulla da mostrare: la Home senza credenziali sarebbe una schermata vuota |
| Credenziali presenti | `home`, **senza ping bloccante** | l'app deve aprirsi anche con il server spento; l'errore emerge quando serve la rete |
| Credenziali rifiutate (401) | `setup` con URL e utente precompilati | focus sul campo password, nessun altro passo da rifare |
| Logout / cambio server | `setup` | back stack svuotato, cache HTTP dell'account cancellata |
| Primo avvio **offline** | `setup` in stato "serve una connessione" | non si salva nulla senza verifica: un account non verificato non serve a nessuno |

Regola generale: **il login non è un gate all'avvio**, è un gate alla prima configurazione e alle richieste di rete. Questo è il punto in cui il watch si distingue dal telefono (che mostra `ServerUnreachableDialog` all'avvio).

### 12.2 Perché un wizard e non un form

Su 192 dp la tastiera Wear occupa tutto lo schermo. Un form con tre campi affiancati alla tastiera
non è compilabile: si vede un campo alla volta e il resto scorre sotto il cursore. Il flusso è quindi
un **wizard di quattro passi, un campo per schermata**, con indicatore di passo (4 pallini) sotto il
`TimeText` e `EdgeButton` "Avanti"/"Connetti".

```
        ╭───────────────────╮
        │      12:41        │
        │   ● ● ○ ○         │  passo 2 di 4
        │  Utente           │  title 16 sp
        │ ╭───────────────╮ │
        │ │ nome utente   │ │  TextField, 52 dp
        │ ╰───────────────╯ │
        │  Il nome con cui  │  caption 10 sp
        │  accedi al server │
        │ ╭─────────────╮   │
        │ │   Avanti    │   │  EdgeButton
        │ ╰─────────────╯   │
        ╰───────────────────╯
```

### 12.3 I quattro passi

**1 — Server.** Campo URL con `KeyboardType.Uri`, `ImeAction.Next`, correzione automatica
disattivata. Normalizzazione visibile prima di salvare:

- trim di spazi e slash finali;
- schema mancante → prefisso **`https://`** (default sicuro);
- se l'utente incolla un URL che finisce in `/rest` o `/rest/`, il suffisso viene rimosso (è l'errore
  più comune: `Subsonic.getUrl()` aggiunge già `/rest/`);
- il path intermedio si conserva (`https://host/music` è valido);
- query string e fragment rifiutati;
- sotto il campo compare "Sarà usato: https://…" con il valore normalizzato, così non ci sono
  sorprese dopo il salvataggio.
- **HTTP**: card di avviso "Connessione non cifrata" con conferma esplicita prima di proseguire; il
  testo ricorda che la password viaggia sulla rete. Nessun blocco, ma nemmeno silenzio.

**2 — Utente.** `KeyboardType.Text`, maiuscola automatica disattivata, suggerimenti disattivati,
`ImeAction.Next`.

**3 — Password.** `KeyboardType.Password` + `PasswordVisualTransformation`, icona "Mostra" che la
rende leggibile per l'ultimo controllo, `ImeAction.Done` che avvia la connessione. Sotto il campo, uno
switch **"Bassa sicurezza"** con spiegazione: serve solo ai server molto vecchi che non supportano
token+salt; in quel caso la password viene salvata come `enc:` + hex, esattamente come fa il telefono
(`MusicUtil.passwordHexEncoding`).

**4 — Verifica.** Card con stato: spinner "Connessione…" → esito. In caso di successo mostra nome
server, versione API, badge **OpenSubsonic** se il server espone le estensioni, e il nome con cui
verrà salvato (derivato dall'host, rinominabile poi in Impostazioni: un campo in meno da digitare).
Pulsanti: "Fine" (→ Home) e "Modifica". In caso di errore: messaggio specifico (§12.5), "Riprova"
e "Modifica".

Non esiste un "Salva senza verificare": l'account viene scritto **solo dopo un ping riuscito**, così
non si creano stati a metà (credenziali salvate ma mai funzionanti, download orfani, ecc.).

### 12.4 Tastiera Wear: regole pratiche

- Usare `TextField` di Wear Material3, **non** `BasicTextField` custom: la tastiera di sistema porta
  suggerimenti, dettatura e gestione del focus che una custom perderebbe.
- Un solo campo focusable per schermata del wizard: niente scroll impazzito quando la tastiera si
  apre sopra il contenuto.
- `keyboardOptions`: `KeyboardType.Uri` per l'URL, `Password` per la password, `ImeAction.Next` /
  `Done` coerenti col passo. `keyboardActions` mappano Next → passo successivo e Done → connetti.
- La password non ha dettatura vocale né suggerimenti (li disattiva il sistema con `KeyboardType.Password`).
- **Incolla**: long-press nel campo → "Incolla" dalla clipboard del watch. In Fase 5 il companion
  potrà precompilare l'URL e inviare le credenziali via Data Layer
  ([`../plans/014-wear-companion.md`](../plans/014-wear-companion.md)), ma il campo resta modificabile
  a mano: il watch non deve dipendere dal telefono.
- Niente `Autofill`: su Wear non c'è un provider utile e introducirebbe dipendenze GMS.
- I nomi esatti delle opzioni (`autoCorrectEnabled` vs `autoCorrect`) cambiano tra versioni di
  Compose: si fissano in Fase 0 insieme al resto (§3).

### 12.5 Errori e messaggi

| Esito | Causa | Messaggio | Azione offerta |
|---|---|---|---|
| campo vuoto | validazione locale | "Campo obbligatorio" inline | focus sul campo |
| URL senza schema | normalizzazione | nessun errore: aggiunge `https://` | — |
| URL con `/rest` | normalizzazione | nessun errore: rimuove il suffisso | nota "Sarà usato: …" |
| HTTP | schema non cifrato | "Connessione non cifrata" | conferma esplicita |
| 401 / error 40 | utente o password errati | "Utente o password non validi" | "Modifica" con focus sulla password |
| 403 / error 50 | utente senza permessi | "Utente non autorizzato" | "Modifica" |
| 404 | path sbagliato | "Indirizzo non valido: controlla il percorso" | "Modifica" |
| timeout / DNS | rete o server spento | "Server non raggiungibile" | "Riprova" |
| TLS | certificato non valido | "Certificato non valido" | nessun bypass: "Modifica" |
| risposta non Subsonic | URL di un altro servizio | "Questo indirizzo non è un server Subsonic" | "Modifica" |
| low security attivo ma token accettato | configurazione inutile | avviso "Il server supporta l'accesso sicuro" | switch per disattivarla |

Nessun errore generico tipo "Qualcosa è andato storto": ogni caso ha una causa e un'azione. I
timeout del login sono brevi (**8 s connect, 10 s read**) e dedicati: non si usano i 20/30 s del
client globale, altrimenti su rete LTE debole la schermata sembra bloccata.

### 12.6 Cosa si salva, e dove

| Dato | Dove | Note |
|---|---|---|
| URL, utente, password/token/salt | `SharedPreferences` (equivalente di `SubsonicPreferences`) | stessi nomi di chiave concettuali del telefono |
| account (id, nome, indirizzo, utente, password, lowSecurity, timestamp) | Room `AccountEntity` | un solo account attivo nella v1 |
| download, coda, cronologia | Room | legati all'account attivo |
| cache HTTP | `cacheDir` | svuotata al logout: le risposte contengono dati dell'account |

Differenze volute rispetto al telefono:

- **niente doppio indirizzo locale/remoto**: il watch è spesso fuori casa e il cambio con cooldown di
  15 s è una complicazione del telefono; nella v1 si salva un solo indirizzo. Se servirà, è una
  colonna in più, non un rifacimento.
- **nome server derivato dall'host**, rinominabile: si risparmia un passo di digitazione.
- **`allowBackup=false`** (o regole di esclusione) nel manifest `:wear`: credenziali e database non
  devono finire in backup cloud o `adb backup`.
- la password è salvata come sul telefono (in chiaro per il token, `enc:hex` con bassa sicurezza)
  nella directory privata dell'app: nessuna cifratura aggiuntiva, nessuna dipendenza da GMS.

### 12.7 Flusso tecnico di verifica

```
SetupViewModel.connect(url, user, password, lowSecurity)
  1. normalizza url                      → {url}/rest/
  2. crea SubsonicPreferences            → token = MD5(password + salt), salt = UUID
  3. SetupClient (timeout 8s/10s)        → SystemClient.ping()
  4. ok  → rilegge p/t/s dalla request   → salva AccountEntity + prefs → refresh client → home
     ko  → mappa error code / eccezione  → messaggio di §12.5, nessun salvataggio
```

Il passo 4 replica `SystemRepository.checkUserCredential` del telefono, che dopo il ping rilegge
`p`, `t`, `s` dai parametri della richiesta per persistere il token effettivamente usato. È lo stesso
meccanismo, quindi va riusato da `:core` invece di reimplementarlo: due implementazioni divergenti
di token+salt sono un bug di autenticazione in attesa.

Per la bassa sicurezza vale la stessa regola: usare `passwordHexEncoding` del telefono (hex dei
codepoint, prefisso `enc:`), non una codifica "più corretta" scritta nel modulo watch, altrimenti i
server vecchi che funzionano sul telefono rifiutano il watch.

### 12.8 Stato offline

L'offline è uno stato di prima classe, non un errore.

| Situazione | Comportamento |
|---|---|
| Avvio con account, rete presente | Home immediata, refresh in background, nessun ping bloccante |
| Avvio con account, rete assente | Home in **modalità Solo download**: chip "Offline" persistente, Download e coda disponibili |
| Avvio senza account, rete assente | `setup` con "Serve una connessione per configurare il server" + "Riprova" |
| Library offline | Artisti/Album/Playlist marcati "Offline"; Cartelle e Preferiti solo dalla cache; Download sempre |
| Brano non scaricato, offline | card "Non disponibile offline" + "Vai ai download" |
| Server spento ma rete presente | dopo 3 tentativi, banner "Server non raggiungibile" con "Riprova" e "Vai ai download"; il player continua sui file locali |
| Riconnessione | callback di rete → un retry con backoff (5 s, 15 s, 60 s), stop; `onResume` riprova |
| Cambio account offline | bloccato: "Connettiti per cambiare server" |
| Coda all'avvio | da Room, disponibile offline; se il brano corrente non è locale, si ferma con la card di cui sopra |

Regole: nessuno spinner infinito, nessun retry in loop, nessuna chiamata di rete quando si è in
modalità Solo download (il fallback è silenzioso, la UI dice perché). Il chip "Offline" non è
un errore rosso: è uno stato, quindi colore neutro e testo esplicito.

### 12.9 Logout e cambio server

- In Impostazioni → **Account**: server, utente, spazio download usato.
- **Disconnetti**: dialog con conferma; checkbox **"Elimina anche i download (X GB)"** spenta di
  default.
  Se resta spenta, i download diventano orfani (badge "Account rimosso") e non riproducibili finché
  non si riconfigura lo stesso server.
- Al logout: cancellazione di token/salt/password, svuotamento della cache HTTP, `startDestination =
  setup`, back stack ripulito, `MediaController` rilasciato e coda fermata.
- Cambio di URL con lo stesso utente: avviso che i download sono legati al vecchio server (la chiave
  include il `serverId`); la pulizia resta manuale.

> **Implementato (2026-12-01):** il logout è il bottone **"Disconnetti"** in fondo alle
> Impostazioni; al tocco compare una card con il nome del server e due azioni, **Conferma** e
> **Annulla** (niente casella "elimina anche i download"). Confermando si cancellano credenziali,
> cache libreria/artwork, snapshot del player e si riconfigura il tile; **download e file importati
> restano sul watch**. L'app torna al wizard di setup.

### 12.10 Schizzo Compose (non compilato)

```kotlin
// SetupScreen.kt — wizard, un campo per schermata
enum class SetupStep { Server, Username, Password, Verify }

@Composable
fun SetupScreen(state: SetupUiState, actions: SetupActions) {
    val listState = rememberTransformingLazyColumnState()
    ScreenScaffold(
        scrollState = listState,
        edgeButton = {
            Button(onClick = actions::next, enabled = state.canContinue) {
                Text(if (state.step == SetupStep.Password) "Connetti" else "Avanti")
            }
        },
    ) { padding ->
        TransformingLazyColumn(state = listState, contentPadding = padding) {
            item { StepDots(step = state.step, total = 4) }
            item {
                when (state.step) {
                    SetupStep.Server -> UrlField(state, actions)
                    SetupStep.Username -> UsernameField(state, actions)
                    SetupStep.Password -> PasswordField(state, actions)
                    SetupStep.Verify -> VerifyCard(state, actions)
                }
            }
        }
    }
}

@Composable
private fun UrlField(state: SetupUiState, actions: SetupActions) {
    Column {
        Text("Indirizzo del server", style = MaterialTheme.typography.titleSmall)
        TextField(
            value = state.url,
            onValueChange = actions::onUrlChange,
            placeholder = { Text("https://music.example.com") },
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Uri,
                imeAction = ImeAction.Next,
                autoCorrectEnabled = false,
            ),
            keyboardActions = KeyboardActions(onNext = { actions.next() }),
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        if (state.normalizedUrl != state.url) {
            Text("Sarà usato: ${state.normalizedUrl}", style = MaterialTheme.typography.labelSmall)
        }
        if (state.isCleartext) CleartextWarning(onConfirm = actions::confirmCleartext)
    }
}
```

### 12.11 Stringhe e accessibilità

- Chiavi nuove in `values` + `values-it`, prefissi `setup_` e `login_` (`setup_step_of`, `setup_url_label`,
  `setup_error_credentials`, `setup_warning_cleartext`, `offline_banner`, …), come da `AGENTS.MD` §5.11.
- Errori con `liveRegion = LiveRegionMode.Polite`: TalkBack li annuncia senza spostare il focus.
- L'icona "Mostra password" ha `contentDescription` che cambia con lo stato ("Mostra password" /
  "Nascondi password").
- Campi con label visibile (non solo placeholder): con il font ingrandito il placeholder sparisce
  appena si scrive.

## 13. Download, Locale e gestione dello spazio

> **Implementato in Fase 3 (2026-12-01) in forma ridotta**: una sola schermata **Download**
> (riepilogo spazio, in corso con percentuale, scaricati con dimensione e rimozione con conferma,
> rimozione totale con conferma). Il tap su un album scaricato lo **riproduce offline** da lì, perché
> il dettaglio album richiede rete. Non esistono ancora la schermata **Gestisci** (§13.5) con
> ordinamenti e pin multipli, gli avvisi su rete a consumo, la pausa sotto il 15% di batteria né il
> log degli sfratti: restano in Fase 4. Dalla **Fase 3b** la stessa schermata ha anche la sezione
> **Importati · N** (album raggruppati, tap = riproduzione `file://`, rimozione con conferma,
> rimozione totale con conferma) e i pulsanti "Scansiona cartella adb" / "Scegli file": la Locale
> unisce quindi download e import, ma senza badge di sorgente per riga. **"Scegli file" compare solo
> se il watch ha davvero una DocumentsUI** (`com.android.documentsui` o
> `com.google.android.documentsui`) **con un'attività per `ACTION_OPEN_DOCUMENT`**, esclusi i
> resolver di sistema (`android`, `com.android.intentresolver`): `resolveActivity` da solo rispondeva
> con il resolver, quindi il tap finiva su "nessuna applicazione è in grado di gestire questa
> azione". Senza queste condizioni il bottone non viene disegnato; l'import via adb resta
> disponibile. Il resto del capitolo è il design di riferimento, non lo stato attuale.

### 13.1 Ruolo

Una sola schermata per il contenuto **sul watch**: download dal server e file importati (piano
[`../plans/012-wear-local-import.md`](../plans/012-wear-local-import.md)), con il riepilogo dello
spazio. Non è una seconda coda: tap su un album o un brano riproduce con la coda normale (§8.4).

Ingressi: riga **Download** nel menu Library, chip **Scarica** in Home, e chip "Offline" quando
l'app è in modalità Solo download.

### 13.2 Struttura

```
        ╭───────────────────╮
        │  Locale           │
        │ 4,2 GB · 9,8 liberi│  10 sp, secondario
        │  In corso · 62%   │
        │ ┌───────────────┐ │
        │ │ [art] OK Comp.│ │  64 dp + barra sottile
        │ └───────────────┘ │
        │  Scaricati        │
        │ ┌───────────────┐ │
        │ │ [art] Kid A   │ │  64 dp
        │ │ 10 · 420 MB   │ │
        │ └───────────────┘ │
        │  Importati · 12   │
        │ ╭─────────────╮   │
        │ │  Gestisci   │   │  EdgeButton
        │ ╰─────────────╯   │
        ╰───────────────────╯
```

- **Riepilogo** in due righe da 10 sp: usato / libero, con lo stesso conteggio della schermata
  Gestisci. Niente grafici a torta: su 1.4" un numero leggibile batte un'infografica.
- **In corso**: un album per riga con percentuale, barra e stato (`In pausa`, `In attesa`, `Errore`).
  Tap → dettaglio download (`download/{albumId}`) con Pausa/Riprendi, Annulla, Riprova.
- **Scaricati**: righe album (`AlbumRow` 64 dp) con "N brani · dimensione", ordinate dal download più
  recente; tap → dettaglio album, dove la chip mostra "Scaricato" e permette la rimozione.
- **Importati**: stesse righe, raggruppate per album; i file senza album finiscono in "**Altri
  file**". Il conteggio è nella `SectionHeader` ("Importati · 12").
- **`EdgeButton` "Gestisci"**: apre la schermata di gestione (§13.5). Il play-all non è qui: si
  riproduce toccando un album, o dal Player per la coda corrente.

### 13.3 Modello di spazio

Una sola partizione da 32 GB (nessuna SD). Il budget della v1:

| Voce | Tetto | Politica |
|---|---|---|
| Download | **8 GB** (impostazione: 2 / 4 / 6 / 8) | LRU solo oltre il tetto, con le regole di §13.4 |
| Import | nessun tetto proprio | **mai** sfrattati automaticamente: sono dati dell'utente |
| Cache streaming | 256 MB | LRU automatica |
| Cache artwork | 100 MB | LRU automatica |
| Cache HTTP (OkHttp) | 20 MB | LRU automatica |
| Room + WAL | ~50 MB | non toccata |
| Riserva di sistema | max(1,5 GB, 5%) | sotto questa soglia **nessun nuovo download** |

Spazio utile = libero reale − riserva. Il tetto effettivo dei download è
`min(8 GB, spazio utile)`, così il cap non può mangiarsi la riserva di sistema.

**Soglie mostrate all'utente**

| Libero | Stato | Comportamento |
|---|---|---|
| > 2 GB | verde | tutto abilitato |
| 1–2 GB | giallo | "Spazio in esaurimento" con scorciatoia a Gestisci |
| < 1 GB | rosso | download bloccati con dialogo: "Libera spazio" / "Annulla" |

### 13.4 Prima di scaricare e sfratto

- **Stima**: somma dei `size` dei brani dell'album; se mancano, `durata × bitrate` dichiarato e, in
  ultima istanza, 5 MB per brano. Con gli originali (Q7) la stima è grande: mostrarla prima di
  iniziare, insieme a "Spazio richiesto / disponibile".
- **Controllo**: richiesto + 200 MB di margine deve stare nello spazio utile, altrimenti il download
  non parte e il dialogo offre "Libera spazio" (apre Gestisci ordinato per dimensione).
- **Sfratto LRU** (solo oltre il tetto download, e solo con "Rimuovi i download vecchi" attivo, default ON):
  si rimuovono album **non ascoltati da 30 giorni**, non bloccati (pin), non in coda e non in
  riproduzione, dal meno recente. Ogni sfratto lascia una riga in Gestisci: "Rimossi 3 album · 1,2 GB".
  Mai sfrattati: l'album corrente, i successivi 3 in coda, quelli con pin.
- **Pin**: nel dettaglio album scaricato, chip "Mantieni" (toggle) impedisce lo sfratto. Non serve un
  long-press.
- Gli **import** non entrano mai nello sfratto: se lo spazio non basta, si blocca il download e si
  chiede all'utente cosa rimuovere.

### 13.5 Gestione (`manage`)

- Chip di ordinamento: **Più grandi**, **Mai ascoltati**, **Recenti**.
- Righe da 64 dp: album, "N brani · dimensione · ultimo ascolto", **cestino 48 dp** con conferma.
- Azioni in fondo, ciascuna con conferma e dimensione:
  - "Svuota cache" (streaming + artwork + HTTP; mostra quanto libera);
  - "Rimuovi tutti i download" (lascia gli import);
  - "Rimuovi tutti gli import" (cancella solo le copie dell'app).
- **Rimozione bloccata** per l'album in riproduzione o in download: messaggio "In uso", nessuna
  cancellazione a metà brano. Gli item in coda diventano `UnavailableOffline` (§8.6).
- Dopo ogni rimozione il riepilogo si aggiorna e il totale mostrato deve coincidere con la somma delle
  voci (niente numeri che non tornano).

### 13.6 Download in esecuzione

- Media3 `DownloadManager` + `DownloadService` (`foregroundServiceType="dataSync"`), **un solo
  download alla volta**: su un watch due flussi in parallelo scaldano e consumano senza guadagno.
- Ripresa dopo perdita di rete o riavvio del servizio; ripresa all'apertura dell'app dopo un riavvio
  del watch (nessun auto-start al boot).
- Rete: default su qualsiasi connessione (il watch può avere LTE), con avviso sopra i 200 MB su rete
  cellulare e opzione "Solo Wi-Fi" nelle impostazioni.
- Batteria sotto il 15% e non in carica: download in pausa con messaggio, mai annullato.
- Notifica di avanzamento con percentuale e "Annulla"; niente aggiornamenti a ogni chunk.

### 13.7 Dove si scarica

- **Album intero**: chip "Scarica" nel dettaglio album (§6.4), con stima della dimensione.
- **Brano singolo**: chip download nel Player (§8.3).
- **Playlist**: fuori dalla v1 (la playlist è in sola lettura, senza download di gruppo).
- Il download usa l'URL di **streaming originale** (Q7): nessuna transcodifica, quindi nessuna
  sorpresa di formato rispetto a quanto si ascolta in streaming.

### 13.8 Contabilità e riconciliazione

| Fonte | Cosa misura |
|---|---|
| `DownloadManager.getDownloadIndex()` + file su disco | download completati, in corso, falliti |
| `LocalFileEntity` + `filesDir/local` | import e artwork locale |
| `SimpleCache.getCacheSpace()` | cache streaming |
| dimensione directory artwork + `OkHttp Cache.size()` | cache immagini e HTTP |
| `AppDatabase` (file `.db` + `-wal`) | metadati |

- Riconciliazione all'avvio: download nell'indice senza file → stato `failed` con "Riscarica"; file
  senza riga → quarantena, mai cancellazione silenziosa.
- I totali si calcolano dalle fonti sopra, non da un contatore aggiornato a mano: un contatore a mano
  diverge al primo crash.

### 13.9 Stati

| Stato | UI |
|---|---|
| Nessun contenuto locale | `EmptyState` "Nessun download" + "Scarica un album dalla libreria" |
| Solo import | sezione Scaricati nascosta, Importati visibile |
| Download in corso | sezione In corso in cima, con percentuale |
| Spazio in esaurimento | banner giallo con "Gestisci" |
| Spazio critico | download bloccati, banner rosso, dialogo "Libera spazio" |
| Offline | chip "Offline", tutto il locale resta navigabile e riproducibile |
| Errore di download | riga con "Errore" e "Riprova" nel dettaglio download |

### 13.10 Accessibilità

- Dimensioni sempre con unità e una cifra decimale ("4,2 GB"); mai solo byte.
- La barra di avanzamento ha `progressBarRangeInfo` e la percentuale nel testo, non solo colore.
- Il cestino ha `contentDescription` con il nome dell'album; la conferma è un dialogo, non uno swipe.
- I totali del riepilogo sono un'unica lettura per TalkBack, non due frammenti.

### 13.11 Verifica manuale

- [ ] Download di un album da 10 brani: percentuale in notifica, completamento, riga in Scaricati con dimensione corretta.
- [ ] Annullamento a metà: nessun file orfano, spazio tornato al valore precedente.
- [ ] Download con rete che cade: pausa, ripresa dal punto, nessun duplicato.
- [ ] Album da 2 GB con 1,6 GB liberi: bloccato con dialogo "Libera spazio", nessun download parziale.
- [ ] Sfratto automatico al tetto: rimossi solo album vecchi/non in coda, riepilogo in Gestisci.
- [ ] Pin su un album: non viene mai sfrattato.
- [ ] Rimozione dell'album in riproduzione: bloccata con "In uso".
- [ ] Svuota cache: spazio liberato coerente, playback continua.
- [ ] Import + download insieme: i due totali sommano al riepilogo.
- [ ] Riavvio con download in corso: stato coerente, niente righe duplicate.

## 14. Ricerca e Playlist

Entrambe riusano i componenti di §9: nessun nuovo tipo di riga, solo due composable di contorno
(`SearchField` e `PlaylistRow`).

### 14.1 Ricerca — ingresso e struttura

Ingressi: voce **Cerca** in Home e scorciatoia **Cerca** del tile (il menu Library non la ripete).
La schermata è una sola, con il campo in alto e i risultati sotto.

```
        ╭───────────────────╮
        │ ⌕ Cerca        🎤 │  48 dp: campo + voce
        │  Recenti          │
        │ (beatles)         │  chip 40 dp
        │ (radiohead)       │
        ╰───────────────────╯

        ╭───────────────────╮
        │ ⌕ radiohead    🎤 │
        │ 1 artista · 4 album│  caption
        │  Artisti           │
        │  (R) Radiohead    │
        │  Album             │
        │  [art] Kid A · 2000│
        │  Brani             │
        │  Creep · 3:58     │
        ╰───────────────────╯
```

- **Campo**: `TextField` a tutta larghezza (48 dp), `KeyboardType.Text`, `ImeAction.Search`,
  correzione automatica disattivata; placeholder "Artisti, album, brani". Tap → tastiera Wear a
  schermo intero; Invio (la lente della tastiera) → nasconde la tastiera, toglie il focus e cerca.
- **Voce**: bottone centrato sotto il campo che lancia `RecognizerIntent.ACTION_RECOGNIZE_SPEECH`
  tramite `ActivityResultContracts.StartActivityForResult`. Si usa l'activity di sistema, non
  `SpeechRecognizer` diretto, così non serve `RECORD_AUDIO` nell'app; il risultato riempie il campo e
  avvia la ricerca.
- **Recenti**: massimo 5 chip con le ultime query (Room `RecentSearchEntity`: query, `lastUsedAt`,
  tetto 10 righe), tap per rieseguire; i bottoni delle recenti sono centrati, e "Cancella recenti"
  (anch'esso centrato) è staccato dalla lista da una linea sottile. Non si sincronizzano col telefono.
- **Debounce 400 ms** e minimo 2 caratteri: ogni nuova query invalida la precedente (token di
  richiesta), così una risposta lenta non sovrascrive una ricerca più recente.

### 14.2 Risultati

- Un'unica lista con sezioni **Artisti → Album → Brani**, ciascuna con `SectionHeader` e conteggio
  nella caption in alto ("1 artista · 4 album · 12 brani").
- Payload contenuto: `search3` con `artistCount=5`, `albumCount=10`, `songCount=20`. Sul watch non
  serve "vedi tutti": i limiti sono il design.
- Righe: `ArtistRow`, `AlbumRow`, `TrackRow` nelle varianti di §9; tap su artista/album apre il
  ramo corrispondente, tap su un brano crea una coda con i risultati dei brani a partire dal toccato
  (stessa regola di §8.4: la coda si sostituisce).
- Sezioni vuote nascoste: una ricerca che trova solo album mostra solo Album.

| Stato | UI |
|---|---|
| Query vuota | Recenti (o suggerimento "Cerca artisti, album, brani") |
| In digitazione (< 400 ms o < 2 caratteri) | nessuno spinner: si resta sui risultati precedenti |
| Caricamento | 3 skeleton della riga; i risultati vecchi restano sotto, in grigio |
| Nessun risultato | `EmptyState` "Nessun risultato per …" + chip "Cancella" |
| Errore | `ErrorCard` con "Riprova" e la query conservata |
| Offline | chip "Offline" + ricerca **locale** su download e import (v. §14.3) |

### 14.3 Ricerca offline

Con il server irraggiungibile la ricerca non si spegne: interroga il database locale
(`DownloadEntity` + `LocalFileEntity`, `LIKE` su titolo/artista/album, limite 30) e mostra la caption
"Risultati locali". Nessuna chiamata di rete, nessun timeout da aspettare.

- Se non ci sono corrispondenze: "Nessun risultato nei download" + chip "Vai a Locale".
- La ricerca server torna alla prima richiesta andata a buon fine dopo la riconnessione; non si
  fondono risultati locali e remoti nella stessa lista (sarebbe ambiguo e duplicato).

### 14.4 Playlist

Lista e dettaglio, in **sola lettura** nella v1: niente rinomina, aggiunta, rimozione o riordino.

```
        ╭───────────────────╮
        │  Playlist         │
        │ ┌───────────────┐ │
        │ │ ♪ Mattina  42 │ │  52 dp: avatar 32 + nome + conteggio
        │ │   2h 14m      │ │
        │ └───────────────┘ │
        │ ┌───────────────┐ │
        │ │ ♪ Corsa    18 │ │
        │ └───────────────┘ │
        ╰───────────────────╯

        ╭───────────────────╮
        │  Mattina          │  16 sp, 1 riga
        │  42 brani · 2h 14m│  12 sp
        │  (⇄) Casuale      │  chip
        │  01 Everything…   │  64 dp: titolo + artista
        │     Radiohead     │
        │ ╭─────────────╮   │
        │ │  Riproduci  │   │  EdgeButton
        │ ╰─────────────╯   │
        ╰───────────────────╯
```

- **Lista**: `getPlaylists`; `PlaylistRow` 52 dp con avatar circolare a nota musicale (le playlist
  Subsonic non hanno copertina), nome 14 sp, "N brani · durata" 12 sp. Ordine del server, nessuna
  chip di ordinamento (una lista di nomi non merita un filtro su 192 dp).
- **Dettaglio**: `getPlaylist`; header con nome e conteggio, chip **Casuale**, `TrackRow` variante
  "dettagliata" (titolo + artista, 64 dp) perché in una playlist l'artista cambia brano per brano.
  `EdgeButton` "Riproduci" → coda = playlist in ordine.
- **Download di playlist**: fuori dalla v1 (§13.7); nel dettaglio i brani già scaricati mostrano il
  badge e si riproducono anche offline, gli altri diventano `UnavailableOffline` con "Salta".
- **Offline**: la lista richiede rete (o cache HTTP); se non c'è, `ErrorCard` "Playlist non
disponibile offline" + "Vai a Locale". Un dettaglio già aperto resta visibile dalla cache in memoria.
- **Vuota**: `EmptyState` "Playlist vuota".
- Playlist molto lunghe: `getPlaylist` restituisce tutto, la lista è lazy e la coda si ferma a 100
  brani (§8.4). Nessuna paginazione: il payload è uno solo e resta in memoria finché si resta nel ramo.

### 14.5 Regole comuni

| Aspetto | Regola |
|---|---|
| Cache | risultati e playlist in memoria + cache HTTP; all'ingresso si mostra la cache e si aggiorna in background |
| Errori | `ErrorCard` con azione; nessun toast e nessuno spinner infinito |
| Offline | chip "Offline"; ricerca locale, playlist non disponibile con azione verso Locale |
| Accessibilità | il campo ha label visibile; il conteggio risultati è un'unica lettura; `liveRegion` su vuoto/errore |
| Ritorno | query e posizione di scroll ripristinate tornando da un risultato (`rememberSaveable`) |

### 14.6 Schizzo Compose (non compilato)

```kotlin
// SearchScreen.kt — debounce + token contro le risposte fuori ordine
@Composable
fun SearchScreen(state: SearchUiState, actions: SearchActions) {
    val listState = rememberTransformingLazyColumnState()
    ScreenScaffold(scrollState = listState) { padding ->
        TransformingLazyColumn(state = listState, contentPadding = padding) {
            item {
                SearchField(
                    query = state.query,
                    onQueryChange = actions::onQueryChange,
                    onSubmit = actions::submit,
                    onVoice = actions::startVoice,
                )
            }
            if (state.query.length < 2) {
                item { SectionHeader("Recenti") }
                items(state.recent) { query -> RecentSearchChip(query, onClick = actions::submit) }
            } else {
                item { ResultCount(state.artistCount, state.albumCount, state.songCount) }
                if (state.artists.isNotEmpty()) {
                    item { SectionHeader("Artisti") }
                    items(state.artists) { ArtistRow(it, onClick = actions::openArtist) }
                }
                if (state.albums.isNotEmpty()) {
                    item { SectionHeader("Album") }
                    items(state.albums) { AlbumRow(it, onClick = actions::openAlbum) }
                }
                if (state.songs.isNotEmpty()) {
                    item { SectionHeader("Brani") }
                    itemsIndexed(state.songs) { index, song ->
                        TrackRow(song, index, onPlay = { actions.playSongs(index) })
                    }
                }
            }
        }
    }
}
```

## 15. Impostazioni

### 15.1 Ingresso e struttura

Una schermata a gruppi, senza tab e senza pulsante "Salva": ogni modifica è immediata e persistita.
Ingressi: voce **Impostazioni** in Home (non più nel menu Library) e fine del wizard di setup (§12).

```
        ╭───────────────────╮
        │  Impostazioni     │
        │  Account          │
        │  music.example.com│  12 sp, ellissi
        │  utente · online  │  10 sp
        │  Audio            │
        │  Originale · BT   │
        │  Download         │
        │  8 GB · Wi-Fi off │
        │  Spazio           │
        │  4,2 / 32 GB      │
        │  Companion        │
        │  Collegato        │
        │  Info             │
        │  4.1.0 · API 1.15 │
        ╰───────────────────╯
```

- `SectionHeader` per categoria, `SettingsRow` da 52 dp: label 14 sp a sinistra, valore/chevron 12 sp a
  destra, oppure `Switch` a destra. Tap sulla riga con chevron → sottoschermata con 2–4 scelte
  (`RadioButton` Wear) e una spiegazione di una riga.
- Le sottoschermate sono `settings/audio`, `settings/download`, `settings/account`,
  `settings/companion`, `settings/about`; lo swipe-to-dismiss torna alle Impostazioni.
- I valori nella riga sono **stato reale**, non l'ultima scelta salvata: se il server è offline,
  Account dice "offline" anche se l'URL è corretto.

### 15.2 Account

| Riga | Contenuto | Azione |
|---|---|---|
| Server | host (mai URL con parametri) + stato online/offline | tap → dettaglio con "Verifica connessione" (ping, timeout 8/10 s) |
| Utente | username | tap → wizard in sola modifica utente/password |
| Cambia server | — | conferma: i download restano legati al vecchio `serverId` (v. §12.9) |
| Disconnetti | — | dialogo con checkbox "Elimina anche i download (X GB)" spenta |

- Token e salt non si mostrano mai, nemmeno mascherati.
- "Verifica connessione" mostra esito e versione API; in caso di errore usa i messaggi di §12.5, senza
  duplicare stringhe.
- Se non c'è account (setup interrotto) il gruppo mostra "Nessun account" e una riga "Configura".

### 15.3 Audio

| Riga | Tipo | Default | Note |
|---|---|---|---|
| Qualità streaming | informativa | **Originale** | nessuna transcodifica: è una decisione di progetto (Q7), non modificabile qui |
| Uscita audio | informativa | speaker / cuffie BT | letto dal sistema; nessun routing custom |
| Pausa alla disconnessione delle cuffie | switch | **on** | equivale a `handleAudioBecomingNoisy`; se off, la musica continua dallo speaker |
| Riprendi alla riconnessione | switch | **off** | default off per non ripartire da soli in riunione |
| Streaming solo Wi-Fi | switch | off | su LTE evita consumo dati; se attivo e non c'è Wi-Fi, il remoto diventa "Non disponibile offline" |

- Niente volume (è del sistema), niente equalizzatore, niente ReplayGain nella v1: righe informative
  invece di controlli finti.
- Quando l'uscita è lo speaker e "Riprendi" è off, la card del Player mostra "Cuffie disconnesse"
  invece di ripartire.

### 15.4 Download

| Riga | Tipo | Default | Note |
|---|---|---|---|
| Tetto spazio | scelta 2 / 4 / 6 / 8 GB | **8 GB** | applicato al prossimo download; se il nuovo tetto è sotto l'uso attuale, nessuno sfratto immediato, solo avviso |
| Solo Wi-Fi | switch | off | i download in coda su LTE si mettono in pausa |
| Rimuovi i download vecchi | switch | on | regole di §13.4 (mai import, mai coda/pin); stessa impostazione della categoria Wear OS del telefono |
| Pausa sotto il 15% di batteria | switch | on | riprende quando cambia la condizione |
| Svuota cache streaming | azione | — | mostra quanto libera, conferma |

### 15.5 Spazio

- Riga unica con usato / totale e una barra sottile; tap → `manage` (§13.5).
- Sotto, quattro righe informative da 10 sp: **Download**, **Import**, **Cache**, **Sistema**; i numeri
  vengono dalle fonti di §13.8, non da un contatore.
- Se lo spazio è sotto la soglia gialla, la riga Spazio mostra l'avviso e "Libera spazio" diventa
  l'azione primaria della schermata.
- "Svuota cache" e "Libera spazio" non toccano mai i download senza conferma esplicita.

### 15.6 Companion

Il companion è opzionale (§1 del piano 014): questa sezione deve rendere lo stato comprensibile senza
far pensare che manchi qualcosa.

| Stato | Cosa mostra | Azione |
|---|---|---|
| GMS assente | "Companion non disponibile su questo watch" | nessuna: riga informativa, il resto dell'app funziona |
| App telefono assente / non aggiornata | "Nessun telefono collegato" | "Come configurare a mano" → wizard §12 |
| Collegato | nome del telefono + ultima sincronizzazione | "Dimentica companion" |
| Errore di versione | "Aggiorna l'app sul watch" | riga informativa |

- Il messaggio del companion può essere lungo: la riga lo fa **scorrere da destra a sinistra**
(`LabeledRow(marquee = true)`) invece di troncarlo con "…".
- La riga mostra sempre **messaggio + ora** dell'ultimo stato: "Credenziali incomplete" vecchio di
giorni resta datato, così non si scambia per l'esito di un invio appena fatto. La schermata rilegge
lo stato ogni 2 s mentre è visibile.
- Un account rifiutato dice **quale** dato manca (`manca l'indirizzo del server` / `il nome utente` /
`la password o il token`): senza il dettaglio il rifiuto non era diagnosticabile dall'utente.
- Lato telefono la categoria Wear OS ha **Verifica collegamento**: Play Services, orologio
raggiungibile, stato ricevuto. Serve perché il toast "Inviato" non prova la consegna.

- Switch **"Consenti invio dal telefono"** (default on): se off, il watch ignora credenziali,
  impostazioni e richieste; l'account esistente resta.
- "Dimentica companion" cancella richieste pendenti e stato di sincronizzazione, **non** l'account né
  i download.
- Le tre impostazioni sincronizzabili (tetto, solo Wi-Fi, sfratto) mostrano "dal telefono" quando
  l'ultimo valore è arrivato da lì; una modifica locale le rende di nuovo locali.

### 15.7 Info

- Versione app e build, versione API del server, badge **OpenSubsonic** se disponibile, licenza
  GPLv3 come riga informativa.
- Nessun link a siti esterni dal watch: il browser non c'è e aprirebbe il telefono.
- "Ripristina impostazioni predefinite" in fondo: conferma esplicita, non tocca account, download o
  import.

### 15.8 Persistenza e sincronizzazione

Chiavi in `SharedPreferences` del modulo `:wear` (separate da quelle di `:app`):

| Chiave | Tipo | Default |
|---|---|---|
| `stream_wifi_only` | bool | false |
| `pause_on_headset_disconnect` | bool | true |
| `resume_on_headset_reconnect` | bool | false |
| `download_cap_gb` | int (2/4/6/8) | 8 |
| `wifi_only_downloads` | bool | false |
| `auto_evict` | bool | true |
| `pause_downloads_low_battery` | bool | true |
| `allow_companion` | bool | true |
| `companion_last_sync` | long | 0 |

- Le chiavi `download_cap_gb`, `wifi_only_downloads`, `auto_evict` sono quelle che il companion può
  sovrascrivere (piano 014 §7); le altre restano locali e nessun invio dal telefono le tocca.
- Nessuna migrazione da `:app`: il watch parte con i default, non eredita le preferenze del telefono.

### 15.9 Stati e accessibilità

| Stato | UI |
|---|---|
| Normale | gruppi con valori reali |
| Offline | Account "offline"; Download/Spazio restano modificabili |
| Companion assente | riga informativa, nessun errore rosso |
| Spazio critico | Spazio in evidenza, azione primaria "Libera spazio" |

- Ogni riga con `Switch` ha `semantics { toggleableState }` e il valore letto da TalkBack
  ("Rimuovi i download vecchi, attivo").
- Le righe con chevron hanno `contentDescription` che include il valore corrente.
- Font scaling: label a 1 riga con ellissi, valore che può sparire prima del testo principale.

### 15.10 Schizzo Compose (non compilato)

```kotlin
// SettingsScreen.kt — gruppi + righe, nessun pulsante Salva
@Composable
fun SettingsScreen(state: SettingsUiState, actions: SettingsActions) {
    val listState = rememberTransformingLazyColumnState()
    ScreenScaffold(scrollState = listState) { padding ->
        TransformingLazyColumn(state = listState, contentPadding = padding) {
            item { SectionHeader("Account") }
            item {
                SettingsRow(
                    label = state.serverHost,
                    value = state.accountStatus,      // "utente · online"
                    onClick = actions::openAccount,
                )
            }
            item { SectionHeader("Audio") }
            item {
                SettingsRow(
                    label = "Qualità streaming",
                    value = "Originale",
                    enabled = false,
                )
            }
            item {
                SettingsToggleRow(
                    label = "Pausa alla disconnessione",
                    checked = state.pauseOnHeadsetDisconnect,
                    onCheckedChange = actions::setPauseOnHeadsetDisconnect,
                )
            }
            item { SectionHeader("Spazio") }
            item {
                SettingsRow(
                    label = "4,2 GB di 32 GB",
                    value = "Gestisci",
                    onClick = actions::openManage,
                )
            }
            item { SectionHeader("Companion") }
            item { CompanionStatusRow(state.companion, actions) }
        }
    }
}
```

## 16. Verifica manuale (watch reale)

- [ ] A 192 dp equivalente (o sul watch più piccolo disponibile) nessun testo toccato dal bordo curvo.
- [ ] Font di sistema al massimo: titoli a 1 riga, nessun controllo sotto la EdgeButton.
- [ ] Home: "Riprendi" corretto dopo un riavvio; offline mostra i download e non chiama il server.
- [ ] Library: tutte e 8 le voci raggiungibili col rotore; "Download" apre Locale, "Impostazioni" apre §15.
- [ ] Artisti: header di iniziale corretti, avatar con l'iniziale, tap → album dell'artista.
- [ ] Album: chip Recenti/A-Z/Casuale cambiano l'ordine e restano dopo il riavvio; "Carica altri" non duplica righe.
- [ ] Dettaglio album: "Riproduci" parte dall'inizio, tap su un brano parte da lì; album multi-disco mostra i separatori.
- [ ] Preferiti: tre sezioni nell'ordine giusto, sezioni vuote nascoste, "Riproduci tutto" funzionante.
- [ ] Cartelle: 3 livelli di profondità, "Su" corretto, brano toccato → parte con la cartella in coda.
- [ ] Cartelle: cartella vuota, errore di rete e nome lunghissimo non rompono il layout.
- [ ] Player: play/pause sempre raggiungibile senza scroll; seek col rotore a passi di 5 s.
- [ ] Player: ALAC → messaggio chiaro, nessun crash; brano scaricato → "Offline" e riproduzione.
- [ ] Coda: album da 12 brani → "Riproduci" parte da 1, tap sul 5 parte dal 5; "Casuale" mescola e disattivarlo ripristina l'ordine.
- [ ] Coda: album da 150 brani → troncamento a 100 con avviso, taglio dal brano toccato.
- [ ] Coda: "Modifica" → sposta il brano 4 in cima, la riproduzione non si interrompe, ordine persistito dopo riavvio.
- [ ] Coda: rimuovi il brano corrente → parte il successivo; rimuovi l'ultimo → resta il precedente in pausa.
- [ ] Coda: rimozione + "Annulla" entro 5 s → brano reinserito nella posizione esatta.
- [ ] Coda: "Svuota" con 8 brani successivi → restano corrente e precedenti, conferma rispettata.
- [ ] Coda: shuffle attivo → modifica disabilitata con messaggio; "Disattiva casuale" riabilita il riordino.
- [ ] Coda: rimuovere un brano scaricato non cancella il download e non ferma un download in corso.
- [ ] Coda: ultima rimozione → "Coda vuota" con "Vai alla libreria", servizio fermato.
- [ ] Riavvio del watch con coda e brano a metà: Player in pausa sulla posizione salvata, nessun autoplay.
- [ ] Modalità aereo con coda mista (scaricati + remoti): si ferma sul remoto con "Salta al prossimo disponibile"; nessun crash.
- [ ] Rete disattivata a metà brano in streaming: pausa con posizione conservata, "Riprova" riprende.
- [ ] Cuffie BT disconnesse: pausa; riconnessione: nessun autoplay.
- [ ] Riproduzione offline 30 min con schermo spento: nessun errore, consumo annotato.
- [ ] Ricerca: 2 caratteri + Invio → risultati con conteggio; una query nuova durante il caricamento non mostra risultati vecchi.
- [ ] Ricerca vocale: il chip microfono apre il riconoscimento, il testo riempie il campo e la ricerca parte.
- [ ] Ricerca offline: risultati locali solo da download/import, caption "Risultati locali", nessun timeout.
- [ ] Playlist: lista con nome e conteggio; dettaglio con "Riproduci" che parte dal primo brano e "Casuale" che mescola.
- [ ] Playlist offline: lista non disponibile con azione verso Locale; dettaglio in cache con badge sui brani scaricati.
- [ ] Impostazioni: tetto download 8→4 GB senza download in corso → persiste dopo riavvio; con download attivo → avviso, nessuno sfratto immediato.
- [ ] Impostazioni: "Pausa alla disconnessione" off → la musica continua dallo speaker dopo aver spento le cuffie.
- [ ] Impostazioni: "Consenti invio dal telefono" off → un invio dal companion viene ignorato, account e download intatti.
- [ ] Impostazioni: companion non disponibile (GMS assente) → riga informativa, nessun errore, app utilizzabile.
- [ ] Impostazioni: i numeri di Spazio coincidono con quelli della schermata Locale.
- [ ] Ricerca: query con apici/caratteri accentati non rompe il campo né i risultati; rotore scorre i risultati.
- [ ] Swipe-to-dismiss da Player e Cartelle torna alla schermata giusta, non a Home.

## 17. Diario

**2026-11-30 — Coda modificabile.** §8.4 non è più in sola lettura: modalità Modifica esplicita
(niente drag su 192 dp), righe 72 dp con ↑/↓/✕, `moveMediaItem`/`removeMediaItem`, undo 5 s,
"Svuota" solo sui successivi, modifica disabilitata con shuffle attivo, download non toccati dalle
rimozioni, persistenza in Room con debounce e nessun `savePlayQueue` al server. Aggiunte le voci
alla checklist (§16) e `QueueEditRow` a §9.

**2026-11-30 — Impostazioni.** Aggiunto §15: schermata a gruppi (Account, Audio, Download, Spazio,
Companion, Info) con righe 52 dp e sottoschermate di scelta, modifiche immediate senza "Salva",
chiavi `SharedPreferences` del watch (nessuna eredità da `:app`), companion mostrato come opzionale
con stato esplicito quando GMS o telefono mancano, tre sole chiavi sovrascrivibili dal telefono.
Ingresso come ottava riga del menu Library; aggiunte le voci alla checklist (§16).

**2026-11-30 — Ricerca e Playlist.** Aggiunto §14: ricerca con campo Wear + voce via
`RecognizerIntent` (nessun permesso `RECORD_AUDIO`), debounce 400 ms con token anti-risposta-fuori-ordine,
sezioni Artisti/Album/Brani con limiti `search3` (5/10/20), recenti in Room, ricerca **locale** offline
su download e import; playlist in sola lettura con `PlaylistRow`, dettaglio con `TrackRow` a due righe,
`EdgeButton` Riproduci, download di playlist fuori v1. Aggiornata la checklist (§16).

**2026-11-30 — Locale e gestione dello spazio.** Aggiunto §13: schermata Locale con In corso /
Scaricati / Importati e riepilogo usato-libero, Gestisci con ordinamenti e cestino, budget di spazio
(8 GB download configurabile, import mai sfrattati, cache streaming 256 MB, artwork 100 MB, HTTP 20
MB, riserva max(1,5 GB, 5%)), soglie verde/giallo/rosso, blocco dei download senza spazio, sfratto
LRU solo oltre il tetto e solo per album non ascoltati da 30 giorni, non in coda e non con pin.
Ingressi aggiornati (riga Download nel menu, chip Locale in Home, route `downloads`/`manage`).

**2026-11-30 — Design iniziale.** Quattro schermate (Home, Library, Cartelle, Player), shell
`AppScaffold` + `ScreenScaffold`, `TransformingLazyColumn`, navigazione `SwipeDismissableNavHost`,
`EdgeButton` come unica azione primaria, artwork circolare con anello di progresso e modalità seek a
parte. Nessun file di codice: il modulo `:wear` non esiste; questo documento accompagna il piano 010.

**2026-11-30 — Coda e offline nel Player.** Aggiunto §8.4–8.9: coda unica con cap 100 e taglio dal
brano toccato, shuffle/repeat delegati a Media3 con flag persistito, `QueueScreen` allora in sola lettura (poi resa modificabile, voce sopra);
risoluzione della sorgente locale-prima-del-remoto (download, import, streaming originale), due
`SimpleCache` separate (download 8 GB LRU, streaming 256 MB), comportamento su rete che cade (un
retry, pausa, posizione conservata), `WAKE_MODE` per tipo di sorgente, niente autoplay al riavvio né
a riconnessione BT, `savePlayQueue` al server rimandata al companion, scrobble solo online. Aggiunte
le voci corrispondenti alla checklist §16.

**2026-11-30 — Elenchi della Library.** Ampliato §6 con Artisti (header di iniziale, avatar
letterale, niente indice alfabetico), Album (chip Recenti/A-Z/Casuale, paginazione esplicita),
dettaglio album (header 96 dp, chip casuale/scarica/preferito, `EdgeButton` Riproduci, separatori di
disco) e Preferiti (tre sezioni in una lista). Riscritto §9 con i componenti condivisi, `UiState` e
le regole di cache/errore/offline comuni; aggiunte le voci alla checklist §16. Scelta esplicita:
nessun long-press, le azioni stanno nelle chip di dettaglio o nel Player.

**2026-11-30 — Login e offline.** Aggiunto §12: wizard in 4 passi a un campo per schermata (tastiera
Wear a schermo intero), normalizzazione URL (`/rest` rimosso, schema di default `https://`), ping con
timeout brevi 8/10 s, salvataggio solo dopo verifica, errori mappati per codice, offline come stato di
prima classe (avvio senza ping, modalità Solo download, backoff su riconnessione), logout con scelta
sui download. Allineato al meccanismo del telefono (`p/t/s` riletti dalla request,
`passwordHexEncoding` per i server `low_security`).
