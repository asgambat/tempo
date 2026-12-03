# Plan 011 — Bump Kotlin 2.x (prerequisito Compose per `:wear`)

**Base commit:** `develop` @ 2026-11-30 · **Categoria:** toolchain (`gradle:`) · **Sforzo:** S (mezza giornata + una build di release) · **Rischio:** medio
**Stato:** ESEGUITO (2026-11-30) — Kotlin 2.2.0 nel build root; `:app` (tempo) e `:core` compilano, release R8 ancora da verificare

## Risposta breve

Con **AGP 8.8.0 e Gradle 8.10.2** esiste una sola finestra compatibile per Kotlin 2.x: **KGP
2.2.0–2.2.10** (Gradle 7.6.3–8.14, AGP 7.3.1–8.10.0). Non è una scelta di gusto:

| KGP | Gradle supportate | AGP supportate | Verdetto |
|---|---|---|---|
| 1.9.20–1.9.25 | 6.8.3–8.1.1 | 4.2.2–8.1.0 | ❌ Gradle 8.10.2 e AGP 8.8 fuori range |
| 2.0.0 | 6.8.3–8.5 | 7.1.3–8.3.1 | ❌ |
| 2.0.20–2.0.21 | 6.8.3–8.8 | 7.1.3–8.5 | ❌ |
| 2.1.0–2.1.10 | 7.6.3–8.10 | 7.3.1–8.7.2 | ❌ AGP 8.8 fuori range |
| 2.1.20–2.1.21 | 7.6.3–8.12.1 | 7.3.1–8.7.2 | ❌ AGP 8.8 fuori range |
| **2.2.0–2.2.10** | **7.6.3–8.14** | **7.3.1–8.10.0** | ✅ |
| 2.2.20+ | 7.6.3–8.14 | 7.3.1–8.11.1 | ✅ (oltre il necessario) |

Quindi: **KGP 2.2.0 o 2.2.10**, plugin `org.jetbrains.kotlin.plugin.compose` della stessa versione,
`jvmTarget` di `:app` **invariato a 1.8**. Il bump tocca i tre flavor solo in compilazione: non
cambiano manifest, risorse, schema Room, preferenze o `applicationId`, quindi il rollback è un
`git revert` senza migrazioni.

Il rischio reale non è il linguaggio (il codice Kotlin del repo è semplice), ma la **build di
release con R8** e la verifica dei flavor che la CI non costruisce (`notquitemy`, `play`).

## 1. Stato attuale (verificato nel repo)

| Elemento | Valore | Nota |
|---|---|---|
| Kotlin Gradle plugin | **2.2.0** (`build.gradle` root, `buildscript.classpath`) | era 1.8.0 prima della Fase 0; unica versione nel classpath |
| AGP / Gradle / JDK | 8.8.0 / 8.10.2 / 17 (CI zulu 17) | AGP 8.8 richiede almeno Gradle 8.10.2 |
| Plugin applicati | `kotlin-android`, `kotlin-parcelize` | nessun `kapt`, nessun `ksp`, nessun Compose |
| File Kotlin | **105** (102 in `main`, 1 per flavor `MediaService.kt`) | 228 file Java in `main` |
| `@Parcelize` | 27 classi | parceler generati dal plugin |
| Interfacce Kotlin | **0** | le 11 interfacce sono Java (`interfaces/`) |
| `sealed`/`inline`/`value`/`expect` | 0 | nessuna feature sperimentale o avanzata |
| `languageVersion`/`apiVersion` | non impostati | si usa il default della toolchain |
| Uso API rimosse | nessuna occorrenza di `capitalize()`, `toUpperCase()`, `sumBy`, `maxBy`, `minBy` | verificato con grep |
| `@JvmStatic` | concentrato in `util/Preferences.kt` (+ `LocalArtwork`, `QueueMapping`) | oggetti Kotlin, non interfacce |

## 2. Cosa cambia davvero passando a 2.2

### 2.1 Frontend K2 (compilazione)
Kotlin 2.x compila con K2: stesse regole del linguaggio, diagnosi più precise. I punti in cui può
emergere un errore nuovo sono overload resolution, smart cast e accesso a proprietà sintetiche da
getter Java. Nel repo il codice Kotlin è quasi tutto **DTO Gson** (77 file in `subsonic/models`) e
**utility/oggetti** (6 file in `util/`): niente gerarchie complesse, niente interfacce Kotlin,
niente `when` su sealed. Il rischio è quindi "qualche file da sistemare", non "refactor".

### 2.2 Generazione dei default method (`-jvm-default`)
Kotlin 2.2 compila le funzioni di interfaccia come **JVM default methods** (`jvmDefault = ENABLE` è
il default). Nel repo **non esistono interfacce Kotlin**: le 11 interfacce sono Java. Impatto
atteso: **nullo**. Se in futuro `:core` o `:wear` introdurranno interfacce Kotlin, la scelta è
esplicita e verificabile (`jvmDefault = DISABLE` per tornare a `DefaultImpls`).

### 2.3 `@Parcelize`
Il plugin `kotlin-parcelize` segue la versione di Kotlin: 27 classi rigenerano il `CREATOR`. Non
cambia l'API `Parcelable`, ma cambia il bytecode: va rifatta la verifica di build release (R8) e uno
smoke test di navigazione (i `Bundle` con `Child`/`SessionMediaItem` passano di lì).

### 2.4 `jvmTarget` e Java 8
`jvmTarget = "1.8"` resta supportato (è ancora il default del compilatore Kotlin) e resta allineato
a `compileOptions` di `:app`. Nessuna desugaring nuova: `minSdk 24` non cambia. In `:wear` si userà
`11`, che è un modulo separato.

### 2.5 R8 / release
La release è `minifyEnabled + shrinkResources`. Kotlin 2.2 è supportato da AGP 8.8 (la matrice
Android indica AGP 7.3.1–8.10 per Kotlin 2.2), ma i metadata Kotlin cambiano versione: R8 può
emettere warning nuovi. Le regole ProGuard esistenti (`retrofit2.**`, `TypeToken`, `@Keep`) non
dipendono dalla versione di Kotlin. **La build release va comunque eseguita** perché è l'unica che
esercita R8: qui non è possibile.

### 2.6 Cosa *non* cambia
Manifest, risorse, `Room` (l'annotation processor Java non è toccato), `applicationId`,
`versionCode`, preferenze, schema del database, API Media3/Retrofit, comportamento a runtime del
player. Nessuna migrazione dati: il rollback non richiede pulizie di cache o reinstallazioni.

## 3. Rischi per flavor

Tutti e tre i flavor condividono `main` (102 file Kotlin) e differiscono per **un solo** file Kotlin
(`service/MediaService.kt`) più due file Java.

| Flavor | Kotlin specifico | Rischio del bump | Verifica necessaria |
|---|---|---|---|
| `tempo` | `MediaService.kt` con `CastPlayer` | Basso: usa API Java di Media3/CAST; il rischio è R8 sulle regole Cast | `assembleTempoDebug` + `assembleTempoRelease` + smoke test |
| `notquitemy` | `MediaService.kt` senza Cast, nessuna dipendenza GMS | Basso, ma è il flavor **non coperto dalla CI** (`build_develop` costruisce solo `tempo`) | `assembleNotquitemyDebug` esplicito |
| `play` | `MediaService.kt` con Cast, manifest senza AAOS | Basso, come `tempo`; da verificare la release perché è il flavor pubblicato | `assemblePlayDebug` + `assemblePlayRelease` |

Rischi trasversali:

- **`notquitemy`**: non avendo GMS/Cast, un errore di compilazione qui non emerge dalla CI. Va
  compilato a mano prima del merge.
- **ProGuard**: un `keep` mancante su una classe Kotlin 2.2 non si vede in debug. Solo la release
  `minifyEnabled` lo mostra; il test è "apri l'app, fai login, apri una lista, riproduci".
- **Build su host aarch64**: le build Compose sono pesanti; ma questo bump da solo non introduce
  Compose in `:app`, quindi il costo è quello attuale.

## 4. Piano di esecuzione

Un solo tema per commit, come da `AGENTS.MD` §10.

**Passo 0 — baseline (prima di toccare qualsiasi cosa)**
```bash
export JAVA_HOME=/usr/lib/jvm/java-17-openjdk-arm64   # v. §5: l'ambiente ha JDK 25 di default
git switch -c gradle/kotlin-2
task verify                                           # i 3 assemble*Debug devono essere verdi
git tag pre-kotlin2-bump
```

**Passo 1 — bump del solo classpath**
`build.gradle` root: `org.jetbrains.kotlin:kotlin-gradle-plugin:1.8.0` → `2.2.0` (o `2.2.10`).
Nient'altro. Compilare i tre flavor:
```bash
bash ./gradlew :app:compileTempoDebugKotlin :app:compileNotquitemyDebugKotlin :app:compilePlayDebugKotlin
```
Raccogliere ogni warning/errore nuovo: è la misura del rischio K2.

**Passo 2 — DSL e `jvmTarget`**
Sostituire `kotlinOptions { jvmTarget = "1.8" }` con il DSL stabile, mantenendo 1.8:
```groovy
kotlin {
    compilerOptions {
        jvmTarget = org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_1_8
    }
}
```
Serve solo a togliere i warning di deprecazione di `kotlinOptions`; non cambia il bytecode.

**Passo 3 — reverse dependency di Compose (solo quando arriva `:wear`)**
Nel root: `id 'org.jetbrains.kotlin.plugin.compose' version '2.2.0' apply false`. In `:wear`:
`id 'org.jetbrains.kotlin.plugin.compose'`. Nessun `composeOptions.kotlinCompilerExtensionVersion`:
da Kotlin 2.0 il compiler Compose è versionato col plugin Kotlin.

**Passo 4 — release (macchina utente o CI)**
```bash
bash ./gradlew :app:assembleTempoRelease :app:assemblePlayRelease
```
Verificare: nessun warning R8 bloccante, APK installabile, login + browse + playback + download.

**Passo 5 — merge**
Commit unico `gradle: bump Kotlin to 2.2.x`; PR verso `develop`; attendere `build_develop`
(`tempo`). `notquitemy` e `play` restano a carico della verifica manuale.

## 5. Insidia d'ambiente (trovata durante l'analisi)

Su questa macchina `JAVA_HOME` punta a **JDK 25** (`~/.sdkman/candidates/java/current`), mentre il
progetto richiede **JDK 17** e la CI usa zulu 17. Gradle 8.10.2 non dichiara supporto a JDK 25: una
build lanciata con l'ambiente attuale può fallire per motivi che non c'entrano col bump. Prima di
qualsiasi verifica:

```bash
export JAVA_HOME=/usr/lib/jvm/java-17-openjdk-arm64   # oppure openjdk-17
```

Su host aarch64 resta valido `QEMU_LD_PREFIX=/usr/x86_64-linux-gnu` e il daemon va fermato prima
(`docs/BUILD.md` §1.1); `task compile` e `task verify` lo impostano da soli.

## 6. Piano di rollback

Il bump è progettato per essere **reversibile senza dati**: nessuna migrazione Room, nessuna chiave
di preferenza nuova, nessun cambio di `applicationId` o manifest.

**R0 — prima del merge**: `git switch -` e il branch `gradle/kotlin-2` resta; il tag
`pre-kotlin2-bump` identifica l'ultimo stato noto buono.

**R1 — revert del solo commit di bump** (dopo il merge):
```bash
git revert <sha-del-bump>
bash ./gradlew --stop
task verify
```
Effetto: si torna a Kotlin 1.8.0. Se `:wear` è già nel branch con il suo commit separato, va rimosso
o messo in attesa: `:wear` **non compila** senza Kotlin 2.x (Compose Material3 attuale). Il revert
non tocca `:core`, che è indipendente.

**R2 — se fallisce solo la release (R8)**: non fare revert subito. Prima verificare se il problema è
una regola `keep` mancante; solo se non è risolvibile, tornare a 1.8 e rinviare `:wear`.

**R3 — se fallisce un singolo file Kotlin**: correggere la diagnosi K2 (di solito un cast esplicito o
una proprietà sintetica sostituita dal getter), non tutto il build. Il bump resta.

**R4 — piano B per `:wear` senza Kotlin 2.x** (solo se R1 diventa definitivo):
- *(a)* rinviare `:wear` a dopo un upgrade deliberato di AGP/Gradle (`gradle:` dedicato), che
  allargherebbe la finestra KGP;
- *(b)* Wear Material **2.5** con Compose 1.4/1.5 e Kotlin 1.8: compila, ma contraddice "UI moderna"
  e perde Material3;
- *(c)* build Gradle separata per `:wear` (composite build con il proprio classpath di plugin):
  tecnicamente possibile, ma due build da mantenere e nessun vantaggio reale rispetto ad (a).
  **Non consigliata.**

## 7. Criteri di accettazione

- [ ] `:app` compila su **tutti e tre** i flavor con Kotlin 2.2.x.
- [ ] Nessun errore nuovo; i warning nuovi sono elencati e giustificati (non silenziati in blocco).
- [ ] `assembleTempoRelease` (minify) produce un APK che fa login, browse, playback e download.
- [ ] `assembleNotquitemyDebug` e `assemblePlayDebug` verdi (la CI copre solo `tempo`).
- [ ] `:wear:assembleDebug` compila quando il modulo esiste (Fase 0 del piano 010).
- [ ] Il bump è un commit isolato, revertibile con un comando.

## 8. Riferimenti

- Matrice KGP/Gradle/AGP: <https://kotlinlang.org/docs/gradle-configure-project.html>
- Kotlin 2.2 — default method change: <https://kotlinlang.org/docs/whatsnew22.html>
- Compatibility guide 2.2: <https://kotlinlang.org/docs/compatibility-guide-22.html>
- AGP/D8/R8 per versione di Kotlin: <https://developer.android.com/build/kotlin-support>
- Compose compiler con Kotlin 2.x: <https://developer.android.com/develop/ui/compose/compiler>

## 9. Diario

**2026-11-30 — Eseguito (Fase 0 del piano 010).**
- `build.gradle` root: Kotlin **2.2.0**, `compose-compiler-gradle-plugin` 2.2.0, KSP 2.2.0-2.0.2.
- `jvmTarget` resta 1.8 in `:app`/`:core`; `:wear` usa 11 come previsto.
- Emerso un vincolo non previsto dall'analisi: Room 2.6.1 e Glide 4.16 leggono metadati Kotlin fino
  a 2.0.0 e `javac` falliva con "maximum supported version is 2.0.0". Risolto generando metadati
  2.0.0 (`-Xmetadata-version=2.0.0`) nei due moduli, senza toccare le versioni delle librerie.
- Verifica eseguita solo su `tempo` e `:core` (debug): release R8 e gli altri flavor restano i punti
  aperti del piano.

**2026-11-30 — Analisi.**
- Verificato lo stato del repo: Kotlin 1.8.0, AGP 8.8.0, Gradle 8.10.2, 105 file Kotlin, 27
  `@Parcelize`, 0 interfacce/sealed/inline Kotlin, nessuna API rimossa in uso.
- Conclusione: l'unica finestra compatibile è KGP 2.2.0–2.2.10; `jvmTarget 1.8` resta valido;
  rischio concentrato su build release R8 e sui flavor non coperti dalla CI.
- Trovata incoerenza d'ambiente: `JAVA_HOME` su JDK 25 invece del 17 richiesto.
- Nessuna build eseguita (host aarch64 a risorse limitate): tutte le verifiche di §4 restano da fare.
