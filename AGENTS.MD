# AGENTS.MD — Linee guida per lo sviluppo (umano e agentico)

> **Scopo del file**: dare a chiunque lavori su questo repo — in particolare agli agenti AI nelle iterazioni future — il contesto minimo per intervenire *senza rompere le convenzioni del progetto*.
> Approfondimenti in [`docs/ARCHITECTURE.md`](docs/ARCHITECTURE.md), [`docs/CONVENTIONS.md`](docs/CONVENTIONS.md), [`docs/BUILD.md`](docs/BUILD.md).
> **Regola di manutenzione**: ogni volta che cambia stack, struttura o convenzioni, aggiorna questo file e i doc in `docs/` nello stesso commit.

---

## 1. Il progetto in 30 secondi

- **Andropausa** — client musicale open source (GPLv3) per server **Subsonic / OpenSubsonic**, nativo Android, UI *View-based* (niente Jetpack Compose **in `:app`**), single-activity + Fragment + ViewBinding.
- Single module `:app`, namespace `com.cappielloantonio.tempo`. La versione corrente non va duplicata qui: l'unica fonte di verità è `versionCode`/`versionName` in `app/build.gradle`.
- **`:core` (estratto), `:wear` (Fasi 0–5) e `:companion` (Fase 5).** Il client REST `subsonic/` vive ora in **`:core`** con package invariati; `:app` lo include con `implementation project(':core')` e la configurazione che prima veniva da `App` (cache dir, flag debuggable, context per la connettività) arriva da `SubsonicEnvironment.init(context)` chiamato in `App.onCreate`. `:wear` è l'app Wear OS **standalone** (applicationId `com.cappielloantonio.tempo`, **uguale al flavor `tempo` del telefono** perché il Wearable Data Layer del companion consegna solo tra app con lo stesso package name e la stessa firma; namespace `com.cappielloantonio.tempo.wear`, nomi di classe qualificati per intero nel manifest, nessun flavor), UI **Compose Material3 per Wear**, `minSdk 34`, ABI `armeabi-v7a` + `arm64-v8a`, nessuna dipendenza GMS; contiene setup/login, libreria (artisti, album, cartelle, playlist, preferiti, ricerca), player con sessione media e coda in Room, download offline con tetto configurabile e import di file locali. Il companion telefono → watch vive in **`:companion`** (library Java con `play-services-wearable`, inclusa solo da `tempo`/`play`): il bridge `com.cappielloantonio.tempo.weartransfer` (interfaccia, holder, payload, stato) sta in `:core` perché `:companion` deve implementarlo, e `notquitemy` non vede mai GMS. Il companion opzionale (Fase 5, [`plans/014-wear-companion.md`](plans/014-wear-companion.md)) userà `play-services-wearable` solo per sé: senza GMS l'app resta pienamente utilizzabile. Piano e decisioni: [`plans/010-wear-os-module.md`](plans/010-wear-os-module.md); architettura: [`docs/WEAR.md`](docs/WEAR.md). **Le regole di questo file valgono per `:app` e `:core`; in `:wear` valgono le eccezioni documentate (Kotlin/Compose, coroutine, Room+KSP).**
- **Nessun framework DI** (niente Hilt/Dagger), **nessuna coroutine/RxJava**: si usano singleton espliciti (`App`, `AppDatabase`), `LiveData`/`MutableLiveData`, Retrofit in enqueue. Le scritture Room passano da un `ExecutorService` a thread singolo in `QueueRepository`; gli altri repository usano `Thread` espliciti per le letture sincrone.
- Server remoto: branch `main` (stabile) e `develop` (lavoro corrente).
- Il client REST per GitHub (check aggiornamenti) è separato, nel package `github/`.

## 2. Stack e vincoli di toolchain

| Componente | Valore | Note operative |
|---|---|---|
| JDK | **17** | richiesto da AGP 8.8 (la CI usa zulu 17) |
| Gradle | 8.10.2 (wrapper) | build files in **Groovy DSL** (`build.gradle`, NON `.kts`) |
| AGP | 8.8.0 | |
| Kotlin | 2.2.0 + `kotlin-parcelize` | `jvmTarget = 1.8` in `:app`/`:core`, `11` in `:wear`; Room 2.6.1 e Glide 4.16 leggono metadati fino a 2.0.0, quindi i due moduli compilano con `-Xmetadata-version=2.0.0` |
| compile / target SDK | 35 | `buildToolsVersion 35.0.0` |
| minSdk | 24 | |
| UI | ViewBinding + Navigation 2.8.6 + Material 1.10 | `buildFeatures.viewBinding true` |
| Persistenza | Room 2.6.1 | schema esportato in `app/schemas/` |
| Rete | Retrofit 2.11 + Gson + OkHttp | client Subsonic in `subsonic/`, client GitHub in `github/` |
| Player | Media3 1.5.1 (ExoPlayer + MediaLibraryService) | API instabili → annotare `@UnstableApi` |
| Immagini | Glide 4.16 | `@GlideModule` in `glide/CustomGlideModule.java` |
| Decoder extra | `libs/lib-decoder-ffmpeg-release.aar` | AAR locale, decodifica ALAC/ecc. via `DownloadUtil.buildRenderersFactory()` |

⚠️ Non aggiornare dipendenze/SDK/target come effetto collaterale di un task: in questo repo gli upgrade sono deliberati e committati con prefisso `gradle:`.

**`:wear` (in repo, Fasi 0–4)** ha una toolchain propria — Compose Material3 per Wear, Kotlin 2.x con il plugin `org.jetbrains.kotlin.plugin.compose`, `jvmTarget 11`, `minSdk 34`, ABI `armeabi-v7a` + `arm64-v8a`, Room 2.6.1 con KSP in modalità 1 (`ksp.useKSP2=false` perché Room 2.6.1 non supporta KSP2), `play-services-wearable 19.0.0` usato solo dal `CompanionListenerService` opzionale — ma il plugin Kotlin è unico nel classpath: il bump Kotlin è **condiviso con `:app`** e va in un commit `gradle:` dedicato, verificato sui 3 flavor. Dettagli in [`docs/WEAR.md`](docs/WEAR.md) §2.

## 3. Comandi essenziali e verifica

```bash
./gradlew assembleTempoDebug        # flavor GitHub/F-Droid principale
./gradlew assembleNotquitemyDebug   # flavor F-Droid secondario
./gradlew assemblePlayDebug         # flavor Play Store
./gradlew installTempoDebug         # installazione su device/emulatore
./gradlew :app:compileTempoDebugJavaWithJavac   # verifica di compilazione rapida

# moduli :core e :wear
./gradlew :core:compileDebugKotlin               # verifica del client Subsonic estratto
./gradlew :wear:compileDebugKotlin               # verifica rapida del watch
./gradlew :wear:assembleDebug                    # APK di sideload (adb install -r)
```

- **Non esistono test** (nessun source set `test`/`androidTest`): la verifica minima e obbligatoria di ogni modifica è la **compilazione riuscita di ogni flavor toccato**.
- ⚠️ **Ambiente di sviluppo a risorse limitate (Raspberry Pi 4, 4 GB)**: non lanciare build complete, assemblaggio APK o Gradle in generale se non strettamente necessario; preferisci `task --dry <task>` per ispezionare i comandi e le verifiche più leggere possibili. I comandi pesanti (`build`, `build:all`, `build:release`, `verify`) sono per la macchina dell'utente o per la CI.
- ⚠️ **Pulizia a fine lavoro**: dopo ogni serie di build fermare daemon e processi residui — `task cleanup` (che esegue `gradlew --stop` e segnala eventuali `java`/`gradle` ancora attivi). Nessun processo Java, Kotlin/KSP, AAPT2 o daemon Gradle deve restare in esecuzione a fine sessione: su 4 GB di RAM un daemon da 1 GB sottrae memoria a tutto il resto.
- ⚠️ **Al massimo un core**: un solo job Gradle alla volta e `-Dorg.gradle.workers.max=1` (con `--no-daemon` e `-Dorg.gradle.jvmargs=-Xmx1200m`) su ogni invocazione; niente build in parallelo nella stessa risposta, niente polling che rilanci task Gradle mentre uno gira. I task del `Taskfile.yml` applicano già questi limiti con la variabile `GRADLE_LIMITS` (override solo su hardware più grande: `task GRADLE_LIMITS=...`).
- Se tocchi `service/`, `ui/fragment/ToolbarFragment.java` o `util/Flavors.java`, compila **tutti e tre** i flavor (v. §6).

### Host aarch64 (Raspberry Pi 4)

L'AAPT2 di AGP è un binario x86-64: su host aarch64 ogni `process*DebugResources` fallisce senza
`QEMU_LD_PREFIX=/usr/x86_64-linux-gnu`, e il daemon va fermato prima perché non eredita le variabili
del client. `task compile` / `task verify` rilevano aarch64 da soli e impostano la variabile;
per le chiamate dirette a Gradle la procedura manuale, i tempi misurati, i limiti e i parametri a
memoria ridotta (RAM/zram) sono in [`docs/BUILD.md`](docs/BUILD.md) §1.1.

### Taskfile (go-task)

`Taskfile.yml` nella root incapsula i comandi del ciclo di vita (`task --list` per l'elenco). Punti d'ingresso per gli agenti:
- `task verify` — verifica minima (compilazione dei 3 flavor), equivalente alla regola sopra;
- `task compile` / `task verify` — impostano da soli `QEMU_LD_PREFIX` su host aarch64 (path sovrascrivibile con `task QEMU_LD_PREFIX=/path ...`) e usano `bash ./gradlew`; `task qemu:stop` ferma i daemon e libera la RAM che trattengono; v. `docs/BUILD.md` §1.1;
- `task cleanup` — `gradlew --stop` + elenco dei processi java/gradle rimasti: da eseguire a fine lavoro;
- `task docs:check` — coerenza dei link tra i documenti;
- `task agents:context` — riepilogo rapido del progetto (bootstrap);
- `task flavors` — matrice dei flavor.

Ciclo di release: `task bump [VERSION=x.y.z]` → `task changelog` → `task release:checklist` → `task build:release` → `task release:tag VERSION=x.y.z` (chiede conferma). Variabile `FLAVOR` ammette `Tempo|Notquitemy|Play` (default `Tempo`).

## 4. Architettura in breve

Flusso dati canonico di una lettura:

```
Fragment (UI, ViewBinding)
   │  observe(getViewLifecycleOwner())
   ▼
ViewModel (AndroidViewModel)
   │
   ▼
Repository  ──enqueue──► Subsonic Client (Retrofit, Call<ApiResponse>)
   ▲                            │
   └── MutableLiveData ◄── onResponse: setValue(...) ◄── server Subsonic (JSON)
```

Per il **playback** la UI non parla mai direttamente con ExoPlayer: passa da `MediaManager` (facade statica) → `MediaBrowser` (connesso in `onStart`, rilasciato in `onStop`) → `MediaService` (Media3 `MediaLibraryService`, un'implementazione per flavor). Dettagli completi in `docs/ARCHITECTURE.md`.

Mappa dei package sotto `app/src/main/java/com/cappielloantonio/tempo/`:

| Package | Contenuto | Lingua |
|---|---|---|
| `ui/` | `activity/` (MainActivity, base/BaseActivity), `fragment/` (+`pager/`, `bottomsheetdialog/`), `dialog/`, `adapter/` | Java |
| `viewmodel/` | 38 ViewModel `AndroidViewModel` | Java |
| `repository/` | 19 repository (uno per dominio + `AutomotiveRepository` per Android Auto) | Java |
| `subsonic/` (in `:core`) | client REST Subsonic: `Subsonic.java` (facade), `SubsonicPreferences`, `SubsonicEnvironment` (config iniettata), `RetrofitClient.kt`, `api/` (13 aree, ciascuna con `XService` + `XClient`), `models/` (DTO Gson) | Java + Kotlin (modelli) |
| `github/` | check aggiornamenti: `Github.java`, `GithubRetrofitClient.kt`, `api/release/`, `models/`, `utils/UpdateUtil.java` | Java + Kotlin |
| `database/` | `AppDatabase.java` (Room v10), `dao/` (8 DAO), `converter/DateConverters.kt` | Java |
| `model/` | entità Room + modelli locali (Queue, Server, Download, Chronology, Favorite, RecentSearch, SessionMediaItem, HomeSector, ReplayGain) | Kotlin |
| `service/` | `MediaManager.java` (facade playback), `DownloaderManager.java`, `DownloaderService.java`, `MediaBrowserTree.kt` + `MediaLibraryServiceCallback.kt` (condivisi in `main`); `MediaService` è **per flavor** | Java + Kotlin |
| `provider/` | `ArtworkProvider.java`: `ContentProvider` read-only delle copertine in cache, esposto ad Android Auto (`content://<applicationId>.artwork/<coverArtId>`) | Java |
| `util/` | `Constants.kt`, `Preferences.kt`, `MusicUtil`, `DownloadUtil`, `MappingUtil`, `NetworkUtil`, `UIUtil`, `IndexUtil`, `ReplayGainUtil`, `StreamingCacheDataSource.kt`, `OpenSubsonicExtensionsUtil` | Java + Kotlin |
| `interfaces/` | callback di click/diaolog usate da fragment e adapter (`ClickCallback`, `DialogClickCallback`, …) | Java |
| `helper/` | `ThemeHelper.java`, helper RecyclerView (`helper/recyclerview/`) | Java + Kotlin |
| `glide/` | `CustomGlideModule.java` (cache disco, RGB_565), `CustomGlideRequest.java` | Java |

## 5. Convenzioni irrinunciabili

1. **Java vs Kotlin**: il core legacy è Java (UI, ViewModel, repository, DAO, client REST). Il Kotlin recente vive in: modelli (`subsonic/models/`, `model/`), `util/Constants.kt`, `util/Preferences.kt`, `RetrofitClient.kt`, servizi di flavor (`MediaService.kt`) e dell'albero auto condiviso (`MediaBrowserTree.kt`, `MediaLibraryServiceCallback.kt`). Quando modifichi un file, resta nel suo linguaggio; per file nuovi segui il dominio di pertinenza (modelli/utility nuove → Kotlin ammesso; UI/ViewModel/repo → Java). Nel modulo `:wear` (Fasi 0–4) le regole si invertono: tutto Kotlin + Compose, con coroutine/`StateFlow` ammesse perché il modulo è nuovo e isolato (v. [`docs/WEAR.md`](docs/WEAR.md)).
2. **ViewBinding**: nei fragment il binding si chiama sempre `bind`, viene azzerato in `onDestroyView()` (`bind = null`) e ogni callback asincrona lo null-checka (`if (bind != null)`). Non introdurre DataBinding né Compose.
3. **Repository**: pattern canonico = creare `MutableLiveData`, chiamare `App.getSubsonicClientInstance(false).getXClient().metodo().enqueue(new Callback<ApiResponse>() {...})`, valorizzare in `onResponse` con i null-check a cascata. Metodi "fire and forget" (scrobble, rating, savePlayQueue) restituiscono `void`.
4. **Room**: scritture bloccanti tramite `Thread` + `Runnable` interno + `thread.join()` (v. `QueueRepository`); letture reattive via `LiveData` dal DAO. Non eseguire mai query non-LiveData sul main thread.
5. **Media3**: ogni classe che tocca API instabili Media3 porta `@UnstableApi` (classe o pacchetto). Il player è configurato in `MediaService` (buffering da `Preferences.getBufferingStrategy()`, ReplayGain, handleAudioBecomingNoisy, wake network).
6. **Costanti e navigazione**: tutte le chiavi di Bundle, tipi di lista, tipi media ecc. vivono in `util/Constants.kt`. Navigazione in un unico `res/navigation/nav_graph.xml`; argomenti letti con `requireArguments()`.
7. **Click & callback**: gli adapter ricevono un'interfaccia di `interfaces/` nel costruttore e producono `Bundle` con le costanti di `Constants.kt`; le interfacce hanno metodi `default` vuoti e `@Keep`.
8. **Preferenze**: un solo punto di accesso, `util/Preferences.kt` (object con `@JvmStatic`, chiavi `private const val`). Le schermate impostazioni usano `res/xml/global_preferences.xml` + `SettingsFragment`.
9. **Immagini**: caricare le cover sempre con `CustomGlideRequest.Builder.from(context, coverArtId, ResourceType.X).build().into(view)`, mai Glide grezzo.
10. **Risorse**: prefissi fissi — layout `activity_`, `fragment_`, `item_`, `dialog_`, `bottom_sheet_*_dialog`; menu `*_menu`/`*_popup_menu`; drawable icone `ic_*`; stringhe in `snake_case` con prefisso del dominio (es. `song_list_page_*`).
11. **i18n**: la base inglese è `values/strings.xml` (ogni nuova stringa DEVE finire lì); traduzioni in `values-it`, `values-de`, `values-fr`, `values-ko`, `values-pt`, `values-ru`, `values-zh`. Per-app language via `locale_config.xml`.
12. **Flavor**: nessuna costante di flavor nel `main`; le differenze vivono nei source set `app/src/{tempo,notquitemy,play}` (v. §6).

## 6. Flavor — matrice di replica

| Aspetto | `tempo` (GitHub/F-Droid) | `notquitemy` (F-Droid alt.) | `play` (Play Store) |
|---|---|---|---|
| applicationId | `com.cappielloantonio.tempo` | `com.cappielloantonio.notquitemy.tempo` | `com.cappielloantonio.play.tempo` |
| `service/MediaService.kt` | ✅ con CastPlayer | ✅ senza Cast | ✅ con CastPlayer |
| `service/MediaBrowserTree.kt` + `MediaLibraryServiceCallback.kt` (in `main`) | ✅ | ✅ | ✅ |
| `ui/fragment/ToolbarFragment.java` | ✅ | ✅ | ✅ |
| `util/Flavors.java` | ✅ (init Cast) | ✅ (stub) | ✅ (init Cast) |
| dipendenza `media3-cast` | ✅ | ❌ | ✅ |
| companion watch (`:companion`, `play-services-wearable`) | ✅ | ❌ | ✅ |
| risorse proprie | icone launcher, `ic_splash_logo`, `ic_toolbar_tempo` | icone launcher + `menu/main_page_menu.xml` | icone launcher |
| `AndroidManifest.xml` di flavor | ✅ solo `WearStatusListenerService` | ✅ vuoto (nessuna dichiarazione) | ✅ solo `WearStatusListenerService` |

Nessun flavor dichiara AAOS (piano 009, D1): Android Auto è dichiarato una volta sola in `main` (`com.google.android.gms.car.application` + `auto_app_desc.xml`).

**Regola**: ogni modifica a `MediaService`, `ToolbarFragment`, `Flavors` o al menu va replicata/coordinata su tutti i flavor, mantenendo le differenze di tabella (il flavor `notquitemy` non ha Cast e non dipende da Google Play Services).

## 7. Checklist per task tipici

### 7.1 Nuovo endpoint Subsonic
1. Eventuale modello in `core/src/main/java/com/cappielloantonio/tempo/subsonic/models/*.kt` (data class Gson, campi **nullable**, no annotation Gson custom).
2. Metodo nell'interfaccia `subsonic/api/<area>/<Area>Service.java`: primo parametro sempre `@QueryMap Map<String, String> params`, poi `@Query` espliciti, ritorno `Call<ApiResponse>`.
3. Wrapper in `<Area>Client.java`: `Log.d(TAG, ...)` + passa `subsonic.getParams()`; se serve una nuova area, creare package + getter lazy in `subsonic/Subsonic.java`.
4. Consumare da un repository (pattern §5.3) e poi da ViewModel/Fragment.
5. Se l'endpoint è OpenSubsonic, verificare supporto con `OpenSubsonicExtensionsUtil`.

### 7.2 Nuova schermata
1. `ui/fragment/XFragment.java` + `viewmodel/XViewModel.java` (+ repository se manca).
2. Layout `fragment_x.xml` (gestire `layout-land` se la schermata è scrollabile).
3. Destinazione in `res/navigation/nav_graph.xml`.
4. Costanti Bundle in `Constants.kt`; stringhe in `values/strings.xml` (+ `values-it`).
5. Il fragment implementa `ClickCallback` per ricevere click dagli adapter.

### 7.3 Nuova preferenza
1. Chiave + getter/setter `@JvmStatic` in `util/Preferences.kt`.
2. Controllo in `res/xml/global_preferences.xml` (ivi incluso eventuale nuovo `ListPreference`/`SwitchPreferenceCompat`).
3. Uso a valle via `Preferences.x()`; default documentati nel codice, non cambiare i default esistenti senza motivazione.

### 7.4 Nuova entità Room
1. Entità in `model/*.kt` (eccezione storica: `subsonic.models.Playlist` è anche entità — non spostarla leggiermente).
2. DAO in `database/dao/`, abstract getter in `AppDatabase`.
3. Bump `version` in `AppDatabase` + `@AutoMigration(from = X, to = X+1)`; lo schema viene esportato in `app/schemas/` e va committato.
4. ⚠️ È attivo `fallbackToDestructiveMigration()`: senza migrazione i dati utente (coda, preferiti offline, download metadata) vengono **cancellati**.

### 7.5 Stringhe e traduzioni
1. Nuova stringa sempre in `values/strings.xml` (inglese).
2. Aggiornare almeno `values-it` quando possibile; non modificare i file delle altre lingue se non per correzioni segnalate.
3. Per le release: `fastlane/metadata/android/en-US/changelogs/<versionCode>.txt`.

### 7.6 Release
1. Bump `versionCode`/`versionName` in `app/build.gradle`.
2. Changelog fastlane (§7.5) + eventuali screenshot in `fastlane/metadata/android/en-US/images/`.
3. Tag `x.y.z` → workflow `.github/workflows/github_release.yml` (build `assembleTempoRelease`, firma, GitHub Release). Dettagli in `docs/BUILD.md`.
4. Build continua: ogni push su `develop` → `.github/workflows/build_develop.yml` costruisce **solo il flavor `tempo`** e produce l'artifact `Tempo-<versione>-signed-release` (14 giorni di retenzione); il workflow di release non va modificato senza richiesta esplicita.

## 8. Insidie note e debito tecnico (leggere prima di rifattorizzare)

- `onFailure` dei callback Retrofit: dopo lo sweep del 2026-10-25 non ci sono più callback vuoti (repository con `Log.e(TAG, "Request failed", t)` o `printStackTrace()` nei metodi più vecchi, `ArtistCatalogueViewModel` con il proprio `TAG`). Nel codice nuovo logga sempre l'errore con `Log.e(TAG, ...)`, non reintrodurre il vuoto.
- L'interceptor di logging OkHttp ora scrive il livello **BODY solo in build debuggable**: in release è `NONE` (le URL del client Subsonico contengono `p`/`t`/`s` di autenticazione). Il client GitHub usa `BASIC` in debug, `NONE` in release — non reintrodurre `BODY` incondizionato.
- Le URL costruite a mano (`MusicUtil.getStreamUri/getDownloadUri/getTranscodedDownloadUri`, `CustomGlideRequest.createUrl`) contengono le stesse credenziali: non vanno loggate, nemmeno a livello debug.
- Scritture Room: `QueueRepository` serializza mutazioni e letture sincrone su un unico `ExecutorService` a thread singolo (`QUEUE_EXECUTOR`), così la UI non aspetta il ciclo delete-all/insert-all e le scritture non si accavallano. Gli altri repository usano ancora `Thread + join()` per le letture sincrone: pattern legacy, non estenderlo.
- Il fragment si riconnette al `MediaBrowser` in `onStart` e lo rilascia in `onStop` (`ListenableFuture<MediaBrowser>`): rispetta il ciclo, altrimenti il playback remoto si disallinea.
- `MusicUtil.limitPlayableMedia` limita la coda a 100 elementi (`PLAYABLE_MEDIA_LIMIT`, pre-play 15): tenersene conto negli adapter.
- Cambio server locale/remoto (`Preferences.switchInUseServerAddress`) con cooldown 15 s (`isServerSwitchable`): non rimuovere i timer.
- Scrobbling/chronology: eventi agganciati agli stati del player in `MediaService` (transition, discontinuity, ended) — le modifiche al player possono impattare statistiche e "recently played".
- `Constants.MUSIC_INDEX_OBJECT` punta allo stesso valore di `MUSIC_DIRECTORY_OBJECT` (storico): non "correggere" senza verificare l'uso.
- `isLowScurity()` (typo storico) in `Preferences.kt`: rinominarlo significa toccare `App` e login; fallo solo in un task dedicato con renaming completo.
- La release è `minifyEnabled + shrinkResources`: ogni Riflesson/Gson/reflect nuovo va verificato con regole ProGuard (`app/proguard-rules.pro`, già `keep` per `retrofit2.**` e `TypeToken`).

## 9. Cosa NON fare

- ❌ Non introdurre **in `:app`**: Compose, Hilt/Dagger, RxJava/Coroutines, KSP/kapt (il progetto usa `annotationProcessor`), multidex extra, altri DB. L'unica eccezione è il modulo `:wear` (Fasi 0–4) ([`docs/WEAR.md`](docs/WEAR.md)), che è un modulo separato e non tocca `:app`.
- ❌ Non convertire in massa Java→Kotlin: revisioni illeggibili e conflitti a monte.
- ❌ Non toccare `main` direttamente: si lavora su branch (remoto attivo: `develop`).
- ❌ Non cambiare `applicationId`, `versionCode` o firmare release senza richiesta esplicita.
- ❌ Non aggiungere permission nel manifest se non richiesto (`usesCleartextTraffic` è una scelta per server HTTP locali).
- ❌ Non modificare i file in `mockup/` (branding) né `fastlane/` se non per release/changelog.

## 10. Convenzioni di commit

- Subject breve, inglese, imperativo, con prefissi in uso nel repo: `feat:`, `fix:`, `gradle:` (dipendenze/build), testo nudo ammesso per docs/readme.
- Un tema per commit; gli upgrade di dipendenze sono commit dedicati (`gradle: dependencies update`).

## 11. Documentazione di approfondimento

| Documento | Contenuto |
|---|---|
| [`docs/ARCHITECTURE.md`](docs/ARCHITECTURE.md) | Layer, flussi, playback, client Subsonic, database, download/offline, Android Auto |
| [`docs/CONVENTIONS.md`](docs/CONVENTIONS.md) | Convenzioni di codice, naming, pattern con esempi, risorse, commit |
| [`docs/BUILD.md`](docs/BUILD.md) | Prerequisiti, varianti, firma, CI e checklist di release |
| [`docs/WEAR.md`](docs/WEAR.md) | Modulo `:wear` (Wear OS, Compose) **Fasi 0–5**: stack, architettura, playback, download, import file locali, companion, sideload, limiti |
| [`docs/WEAR-SCREENS.md`](docs/WEAR-SCREENS.md) | Design delle schermate Compose per schermo tondo (Home, Library, Cartelle, Player): misure, stati, accessibilità |
| [`README.md`](README.md) | Presentazione pubblica dell'app (features, screenshot, licenza) |
