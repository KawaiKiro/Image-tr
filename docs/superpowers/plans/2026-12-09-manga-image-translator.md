# 만화 이미지 번역 앱 Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 저장된 만화 이미지 여러 장을 골라, 말풍선 원문을 지우고 한국어를 넣은 번역본을 저장하는 안드로이드 앱을 만든다.

**Architecture:** 단일 `app` 모듈. 글자 다듬기·묶기·글자 크기 맞추기·배경색 추출·조각 나누기·DeepL 통신은 안드로이드 타입을 쓰지 않는 순수 Kotlin으로 두어 JVM 단위 테스트로 검증한다. ML Kit, Bitmap/Canvas, MediaStore, Compose는 얇은 접착층으로만 둔다.

**Tech Stack:** Kotlin 2.0.21, AGP 8.7.x, Gradle 8.14, Jetpack Compose (BOM), ML Kit Text Recognition v2 (bundled `text-recognition`, `text-recognition-japanese`), OkHttp + kotlinx.serialization, kotlinx.coroutines, JUnit4 + MockWebServer + kotlinx-coroutines-test, GitHub Actions.

**Spec:** `docs/superpowers/specs/2026-12-09-manga-image-translator-design.md`

## Global Constraints

- 패키지 `com.mangatranslate.app`, `minSdk 26`, `compileSdk`/`targetSdk` 35, JDK 17 타깃.
- 번역 결과 언어는 `KO` 고정. 선택 UI 없음. 원문 언어는 `SourceLang.EN` / `SourceLang.JA` 중 사용자가 선택.
- 이미지 바이트는 기기 밖으로 나가지 않는다. 네트워크로 나가는 것은 DeepL로 보내는 글자뿐이다. 매니페스트 권한은 `INTERNET`만.
- 원본 파일은 읽기만 한다. 번역본은 `Pictures/MangaTranslate/<yyyyMMdd_HHmmss>/NNN_ko.jpg` (JPEG 품질 92, 원본 해상도).
- 사용자에게 보이는 문구는 전부 한국어, `res/values/strings.xml`에 둔다.
- 순수 로직 파일은 `android.*` 를 import 하지 않는다.
- 각 Task 끝에 `./gradlew :app:testDebugUnitTest` 통과 후 커밋.

## Review Focus

1. 세로로 매우 긴 이미지(높이 10,000px 이상)나 큰 파일 → 메모리 부족으로 죽지 않고 조각으로 처리 (Task 6, 7).
2. DeepL이 보낸 번역 개수가 요청 개수와 다르거나 빈 문자열 → 말풍선에 엉뚱한 글이 들어가지 않고 그 장만 실패 처리 (Task 4, 7).
3. 붙여 넣은 키에 공백·줄바꿈이 섞임 → 잘라내고 정상 동작 (Task 4).
4. 번역문이 상자보다 훨씬 김 → 최소 글자 크기까지 줄이고, 그래도 넘치면 상자를 넓히되 이미지 밖으로 나가지 않음 (Task 5).
5. 고른 이미지를 읽을 수 없음(클라우드 전용, 손상 파일) 또는 EXIF 회전 → 그 장만 실패 표시하고 나머지는 계속, 회전은 바로 세워 처리 (Task 7, 8).

---

## File Structure

```
settings.gradle.kts, build.gradle.kts, gradle/libs.versions.toml, gradlew*, .gitignore
.github/workflows/build.yml
README.md
app/build.gradle.kts
app/src/main/AndroidManifest.xml
app/src/main/res/values/strings.xml, themes.xml
app/src/main/res/font/comic_ko.ttf            # OFL 한글 글꼴
app/src/main/java/com/mangatranslate/app/
  model/Models.kt            # SourceLang, Box, OcrBlock, TextRegion, Placement
  text/TextCleaner.kt
  text/RegionGrouper.kt
  translate/Translator.kt    # interface + TranslateException + Usage
  translate/DeepLTranslator.kt
  layout/TextFitter.kt
  render/BackgroundSampler.kt
  render/PageRenderer.kt     # android
  ocr/Tiler.kt
  ocr/OcrEngine.kt           # interface
  ocr/MlKitOcrEngine.kt      # android
  image/ImageLoader.kt       # android
  image/ImageSaver.kt        # android
  pipeline/TranslationPlanner.kt
  pipeline/PagePipeline.kt   # android
  pipeline/BatchRunner.kt
  data/KeyVault.kt           # android
  data/SettingsStore.kt      # android
  data/SessionStore.kt
  ui/MainActivity.kt, MainViewModel.kt, HomeScreen.kt, ProgressScreen.kt,
     ResultScreen.kt, SettingsScreen.kt
app/src/test/java/com/mangatranslate/app/...   # 위 순수 파일마다 *Test.kt
```

---

### Task 1: 프로젝트 뼈대와 CI

**Files:** Create: Gradle 파일 전부, `AndroidManifest.xml`, `ui/MainActivity.kt`(빈 Compose 화면), `model/Models.kt`, `.github/workflows/build.yml`, `.gitignore`

**Interfaces — Produces (`model/Models.kt`):**

```kotlin
enum class SourceLang(val deepl: String) { EN("EN"), JA("JA") }
data class Box(val left: Int, val top: Int, val right: Int, val bottom: Int) {
    val width: Int; val height: Int
    fun union(o: Box): Box
    fun inflate(px: Int, maxW: Int, maxH: Int): Box   // 이미지 범위로 자름
    fun gapTo(o: Box): Int                             // 겹치면 0, 아니면 가장 가까운 변 사이 거리
}
data class OcrBlock(val box: Box, val lines: List<String>, val lineHeight: Int)
data class TextRegion(val box: Box, val lines: List<String>)
data class Placement(val box: Box, val text: String)
```

- [ ] **Step 1:** `BoxTest` 작성 — `Box(0,0,10,10).gapTo(Box(15,0,20,10)) == 5`, 겹치는 상자는 `0`, `Box(5,5,10,10).inflate(8,12,12) == Box(0,0,12,12)`, `union` 은 둘을 감싸는 최소 상자.
- [ ] **Step 2:** Gradle 뼈대와 `Models.kt` 구현. 의존성은 Tech Stack 그대로. `gradle wrapper --gradle-version 8.14.3`.
- [ ] **Step 3:** `./gradlew :app:testDebugUnitTest :app:assembleDebug` → BUILD SUCCESSFUL.
- [ ] **Step 4:** `build.yml`: push/PR 시 JDK 17로 `testDebugUnitTest assembleDebug`. `v*` 태그 시 Task 10의 릴리스 잡(이 Task에서는 자리만).
- [ ] **Step 5:** Commit `chore: project scaffold`.

### Task 2: TextCleaner

**Files:** Create `text/TextCleaner.kt`, Test `text/TextCleanerTest.kt`

**Interfaces — Produces:** `object TextCleaner { fun clean(lines: List<String>, lang: SourceLang): String }`

- [ ] **Step 1: 테스트**

```kotlin
clean(listOf("I DON'T", "KNOW WHAT", "YOU MEAN."), EN) == "I don't know what you mean."
clean(listOf("SOME-", "THING IS WRONG"), EN) == "Something is wrong"
clean(listOf("WAIT! i'M NOT", "DONE. ARE YOU?"), EN) == "Wait! I'm not done. Are you?"
clean(listOf("Hello there,", "Mr. Kim."), EN) == "Hello there, Mr. Kim."      // 대문자 비율 낮으면 그대로
clean(listOf("  ", "OK"), EN) == "Ok"
clean(listOf("そんな", "バカな！"), JA) == "そんなバカな！"
clean(emptyList(), EN) == ""
```

- [ ] **Step 2:** 실패 확인.
- [ ] **Step 3:** 구현. EN: 줄 trim → 빈 줄 제거 → 줄 끝 `-` 는 다음 줄과 붙임 → 나머지는 공백으로 이음 → 글자 중 대문자 비율이 0.7 이상이면 전부 소문자화 후 문장 첫 글자(`.` `!` `?` 뒤 포함) 대문자화, 단독 `i` 와 `i'm/i'll/i've/i'd` 의 `i` 는 `I`. JA: trim 후 공백 없이 이음.
- [ ] **Step 4:** 통과 확인. **Step 5:** Commit.

### Task 3: RegionGrouper

**Files:** Create `text/RegionGrouper.kt`, Test `text/RegionGrouperTest.kt`

**Interfaces — Consumes:** `OcrBlock`, `TextRegion`, `Box`. **Produces:** `object RegionGrouper { fun group(blocks: List<OcrBlock>, lang: SourceLang): List<TextRegion> }`

- [ ] **Step 1: 테스트**
  - 세로로 `gap = 0.5 × lineHeight` 떨어지고 가로로 겹치는 두 블록 → 영역 1개, `lines` 는 위에서 아래 순.
  - `gap = 2 × lineHeight` → 영역 2개.
  - 글자·숫자가 하나도 없는 블록(`"..."`, `"—"`)과 EN에서 글자 1개짜리 블록(`"l"`)은 제거. JA는 1글자(`"え"`)도 유지.
  - 읽는 순서: EN은 위→아래, 같은 줄대(세로 중심 차가 높이의 절반 이내)는 왼쪽→오른쪽. JA는 같은 줄대에서 오른쪽→왼쪽.
  - 빈 입력 → 빈 목록.
- [ ] **Step 2:** 실패 확인.
- [ ] **Step 3:** 구현. 합치기 기준: `a.box.gapTo(b.box) <= 0.6 × min(a.lineHeight, b.lineHeight)`. 더 합칠 게 없을 때까지 반복(union-find 또는 반복 병합).
- [ ] **Step 4:** 통과 확인. **Step 5:** Commit.

### Task 4: Translator 인터페이스와 DeepL 구현

**Files:** Create `translate/Translator.kt`, `translate/DeepLTranslator.kt`, Test `translate/DeepLTranslatorTest.kt` (MockWebServer)

**Interfaces — Produces:**

```kotlin
interface Translator {
    /** 결과 크기는 texts 와 같다. 아니면 TranslateException.BadResponse. */
    suspend fun translate(texts: List<String>, source: SourceLang, context: String): List<String>
}
data class Usage(val used: Long, val limit: Long)
sealed class TranslateException(msg: String) : Exception(msg) {
    class InvalidKey : TranslateException; class QuotaExceeded : TranslateException
    class Network(cause: Throwable?) : TranslateException; class BadResponse(detail: String) : TranslateException
}
class DeepLTranslator(
    apiKey: String, client: OkHttpClient,
    baseUrlOverride: String? = null, private val backoffMs: (attempt: Int) -> Long = { 1000L shl it }
) : Translator { suspend fun usage(): Usage; companion object { fun baseUrlFor(key: String): String } }
```

- [ ] **Step 1: 테스트**
  - `baseUrlFor("abc:fx") == "https://api-free.deepl.com"`, `baseUrlFor("abc") == "https://api.deepl.com"`, `baseUrlFor("  abc:fx\n")` 도 free.
  - 요청: `POST /v2/translate`, 헤더 `Authorization: DeepL-Auth-Key abc:fx`(키는 trim), JSON 본문 `text == [..]`, `source_lang == "EN"`, `target_lang == "KO"`, `context` 는 넘긴 값.
  - 응답 `{"translations":[{"text":"안녕"},{"text":"잘 가"}]}` → `listOf("안녕","잘 가")`.
  - 글 120개 → 요청 3번(50/50/20), 결과 120개가 순서대로.
  - 403 → `InvalidKey`, 456 → `QuotaExceeded`, 재시도 없음.
  - 429 두 번 뒤 200 → 성공, 요청 3번. 500 네 번 → `Network` (최대 3회 재시도).
  - 번역 개수가 요청과 다름 → `BadResponse`. 빈 `texts` → 요청 없이 빈 목록.
  - `usage()`: `GET /v2/usage` 의 `{"character_count":5,"character_limit":500000}` → `Usage(5, 500000)`.
- [ ] **Step 2:** 실패 확인. **Step 3:** 구현 (테스트에서는 `backoffMs = { 0 }`). **Step 4:** 통과 확인. **Step 5:** Commit.

### Task 5: TextFitter

**Files:** Create `layout/TextFitter.kt`, Test `layout/TextFitterTest.kt`

**Interfaces — Produces:**

```kotlin
fun interface TextMeasurer { fun width(text: String, sizePx: Float): Float }
data class FitResult(val sizePx: Float, val lines: List<String>, val box: Box)
object TextFitter {
    const val MIN_SIZE = 14f; const val LINE_SPACING = 1.25f; const val MAX_WIDEN = 1.3f
    fun fit(text: String, box: Box, imageW: Int, imageH: Int, maxSizePx: Float, m: TextMeasurer): FitResult
}
```

- [ ] **Step 1: 테스트** (측정기: `width = text.length × size × 1.0`)
  - 짧은 글 + 큰 상자 → `sizePx == maxSizePx`, 한 줄.
  - 줄바꿈은 공백에서 먼저, 한 낱말이 상자 폭보다 길면 글자 단위로 자름. 모든 줄 `width <= box.width`.
  - `lines.size × sizePx × 1.25 <= box.height` 가 되는 가장 큰 크기(0.5px 오차 이내)를 고름.
  - `MIN_SIZE` 로도 안 들어가면 상자 폭을 가운데 기준 최대 1.3배까지 넓힘. 결과 `box` 는 `0..imageW` 밖으로 나가지 않음.
  - 그래도 넘치면 `MIN_SIZE` 로 반환(잘라내지 않음). 빈 글 → `lines` 가 빈 목록.
- [ ] **Step 2–5:** 실패 확인 → 이분 탐색으로 구현 → 통과 → Commit.

### Task 6: BackgroundSampler 와 Tiler

**Files:** Create `render/BackgroundSampler.kt`, `ocr/Tiler.kt`, Tests 각각

**Interfaces — Produces:**

```kotlin
data class Fill(val argb: Int, val uniform: Boolean)
object BackgroundSampler { fun sample(pixels: IntArray, width: Int, height: Int, box: Box): Fill }
object Tiler {
    const val MAX_TILE = 2000; const val OVERLAP = 300
    fun tiles(imageHeight: Int): List<IntRange>                      // 세로 구간
    fun merge(perTile: List<Pair<Int, List<OcrBlock>>>): List<OcrBlock>   // (조각 top, 조각 좌표 블록)
}
```

- [ ] **Step 1: 테스트**
  - 흰 배경에 검은 글자가 든 상자 → `Fill(0xFFFFFFFF, uniform = true)`. 검은 배경 → 검정, uniform.
  - 상자 테두리 1px 바깥 둘레의 색이 반반(빨강/파랑) → `uniform == false`, 색은 둘레 픽셀의 채널별 중앙값.
  - 이미지 가장자리에 붙은 상자 → 범위 밖 접근 없이 동작.
  - `tiles(1500) == listOf(0..1499)`. `tiles(10000)`: 각 구간 길이 ≤ 2000, 이웃 구간은 300 겹침, 합쳐서 `0..9999` 를 덮음.
  - `merge`: 좌표를 원본 기준으로 옮기고, 겹침 구간에서 두 번 읽힌 블록(IoU > 0.5)은 하나만 남김.
- [ ] **Step 2–5:** 실패 확인 → 구현(uniform 기준: 둘레 픽셀의 90% 이상이 중앙값에서 채널당 ±24 이내) → 통과 → Commit.

### Task 7: 한 장 처리 (접착층 + TranslationPlanner)

**Files:** Create `ocr/OcrEngine.kt`, `ocr/MlKitOcrEngine.kt`, `image/ImageLoader.kt`, `image/ImageSaver.kt`, `render/PageRenderer.kt`, `pipeline/TranslationPlanner.kt`, `pipeline/PagePipeline.kt`, `res/font/comic_ko.ttf`; Test `pipeline/TranslationPlannerTest.kt`

**Interfaces — Consumes:** Task 1–6 전부. **Produces:**

```kotlin
interface OcrEngine { suspend fun read(bitmap: Bitmap, lang: SourceLang): List<OcrBlock> }
object TranslationPlanner {
    /** 영역 → 다듬기 → 번역 → 배치. 다듬은 글이 빈 영역은 건너뜀. */
    suspend fun plan(regions: List<TextRegion>, lang: SourceLang, t: Translator): List<Placement>
}
sealed interface PageResult {
    data class Done(val output: Uri) : PageResult
    data class NoText(val output: Uri) : PageResult          // 원본을 그대로 복사해 저장
    data class Failed(val reason: FailReason) : PageResult
}
enum class FailReason { UNREADABLE, INVALID_KEY, QUOTA, NETWORK, BAD_RESPONSE }
class PagePipeline(ctx: Context, ocr: OcrEngine, translator: Translator) {
    suspend fun run(source: Uri, lang: SourceLang, outDir: String, index: Int): PageResult
}
```

- [ ] **Step 1: 테스트 (`TranslationPlannerTest`, 가짜 Translator)**
  - 영역 3개 → 번역기에 글 3개가 읽는 순서로 한 번에 전달되고, `context` 는 세 글을 `\n` 으로 이은 값.
  - 결과 `Placement` 의 `box` 는 각 영역의 `box`, `text` 는 같은 순번의 번역.
  - 다듬은 글이 빈 영역은 번역기로 가지 않고 결과에도 없음. 영역 0개 → 번역기 호출 없음.
  - 번역이 빈 문자열인 항목은 결과에서 제외(원문을 지우지 않음).
  - 번역기가 `BadResponse` 를 던지면 그대로 전파.
- [ ] **Step 2:** 실패 확인. **Step 3:** `TranslationPlanner` 구현, 통과 확인.
- [ ] **Step 4:** 접착층 구현.
  - `ImageLoader.load(uri): Bitmap?` — EXIF 회전 적용, 픽셀 수가 4,000만을 넘으면 `inSampleSize` 로 줄임, 읽기 실패 시 `null`.
  - `MlKitOcrEngine` — `Tiler.tiles` 로 나눠 조각마다 인식, `Tiler.merge`. EN은 `TextRecognizerOptions`, JA는 `JapaneseTextRecognizerOptions`. `lineHeight` 는 블록 안 줄 상자 높이의 중앙값(JA 세로줄은 줄 상자 폭).
  - `PageRenderer.render(src: Bitmap, placements: List<Placement>): Bitmap` — 영역을 `lineHeight × 0.3`(최소 4px) 넓혀 `BackgroundSampler` 로 채움 색 결정. `uniform` 이면 불투명 사각형, 아니면 알파 230의 둥근 사각형(반지름 = 높이의 15%). `TextFitter` 로 글 배치, `maxSizePx = 원문 lineHeight × 1.1`, 가운데 정렬, 글자색은 채움 색 밝기 > 0.5 이면 검정 아니면 흰색.
  - `ImageSaver.save(bitmap, outDir, name): Uri` — MediaStore `Pictures/MangaTranslate/<outDir>/`.
  - `PagePipeline.run` — 예외를 `FailReason` 으로 변환. `Placement` 가 0개면 원본을 복사 저장하고 `NoText`.
  - 글꼴: `google/fonts` 의 OFL 한글 글꼴 굵은 체 1종을 `comic_ko.ttf` 로 넣고 라이선스 파일을 `app/src/main/assets/licenses/` 에 둔다.
- [ ] **Step 5:** `./gradlew :app:testDebugUnitTest :app:assembleDebug` 통과, Commit.

### Task 8: 묶음 실행과 저장소

**Files:** Create `pipeline/BatchRunner.kt`, `data/KeyVault.kt`, `data/SettingsStore.kt`, `data/SessionStore.kt`; Test `pipeline/BatchRunnerTest.kt`, `data/SessionStoreTest.kt`

**Interfaces — Produces:**

```kotlin
data class PageState(val source: String, val status: Status, val output: String? = null, val reason: FailReason? = null)
enum class Status { WAITING, WORKING, DONE, NO_TEXT, FAILED }
data class BatchState(val id: String, val lang: SourceLang, val pages: List<PageState>, val running: Boolean, val stoppedBy: FailReason? = null)
class BatchRunner(private val runPage: suspend (source: String, lang: SourceLang, outDir: String, index: Int) -> PageResultLite) {
    val state: StateFlow<BatchState?>
    suspend fun start(id: String, sources: List<String>, lang: SourceLang)
    suspend fun retry(index: Int)
    fun cancel()
}
class SessionStore(dir: File) { fun save(s: BatchState); fun list(): List<BatchState>; fun delete(id: String) }   // 최신순, JSON 파일
```

`PageResultLite` 는 `PageResult` 의 `Uri` 를 `String` 으로 바꾼 순수 형태로, 같은 파일에 둔다: `sealed interface PageResultLite { data class Done(val output: String); data class NoText(val output: String); data class Failed(val reason: FailReason) }`. `FailReason` 은 순수 enum 이므로 `model/Models.kt` 로 옮겨 양쪽에서 쓴다. `PagePipeline` 결과는 뷰모델에서 변환해 넘긴다.

- [ ] **Step 1: 테스트**
  - 3장 성공 → 순서대로 `WORKING → DONE`, 끝나면 `running == false`.
  - 2번째가 `NETWORK` 또는 `UNREADABLE` 실패 → 2번째만 `FAILED`, 3번째는 계속 처리.
  - 2번째가 `QUOTA` 또는 `INVALID_KEY` → 즉시 멈춤, 3번째는 `WAITING` 으로 남고 `stoppedBy` 설정. 1번째 결과는 유지.
  - `cancel()` → 진행 중인 장 이후는 `WAITING`, `running == false`, 끝난 장 유지.
  - `retry(1)` → 그 장만 다시 실행해 상태 갱신.
  - `SessionStore`: 저장 후 `list()` 로 같은 값 복원, 최신순, 깨진 JSON 파일은 건너뜀.
- [ ] **Step 2–3:** 실패 확인 → 구현. `KeyVault` 는 AndroidKeyStore AES/GCM 로 키를 암호화해 앱 전용 파일에 저장(`save(key)`, `load(): String?`, 저장 전 trim). `SettingsStore` 는 마지막 원문 언어를 SharedPreferences 에 저장.
- [ ] **Step 4–5:** 통과 확인, Commit.

### Task 9: 화면

**Files:** Create `ui/MainViewModel.kt`, `HomeScreen.kt`, `ProgressScreen.kt`, `ResultScreen.kt`, `SettingsScreen.kt`; Modify `ui/MainActivity.kt`, `res/values/strings.xml`

**Interfaces — Consumes:** `BatchRunner`, `SessionStore`, `KeyVault`, `SettingsStore`, `DeepLTranslator.usage()`, `PagePipeline`.

- [ ] **Step 1:** `MainViewModel` — 화면 상태(`Home/Progress/Result/Settings`), `pick(uris)`, `cancel()`, `retry(i)`, `saveKey(k)`, `refreshUsage()`. 키가 없을 때 `pick` 하면 설정으로 보냄.
- [ ] **Step 2:** `HomeScreen` — 원문 언어 선택(영어/일본어, 마지막 선택 기억), "이미지 고르기"(`PickMultipleVisualMedia`, 이미지 전용), 최근 번역 묶음 목록(누르면 결과 화면), 설정 버튼.
- [ ] **Step 3:** `ProgressScreen` — "N / M 번역 중" + 진행 막대 + 취소. 진행 중 `FLAG_KEEP_SCREEN_ON`. 멈춤 사유(`QUOTA`, `INVALID_KEY`)는 한국어 안내와 설정 이동 버튼.
- [ ] **Step 4:** `ResultScreen` — `HorizontalPager`, 두 손가락 확대, 길게 누르는 동안 원본 표시, 실패한 장에는 사유와 "이 장 다시 번역", 글자 없는 장에는 "글자 없음" 표시.
- [ ] **Step 5:** `SettingsScreen` — DeepL 키 입력(가려서 표시)/저장, "사용량: used / limit자" 와 새로고침, 키 발급 안내 문구.
- [ ] **Step 6:** `./gradlew :app:testDebugUnitTest :app:assembleDebug :app:lintDebug` 통과, Commit.

### Task 10: 릴리스

**Files:** Modify `.github/workflows/build.yml`, `app/build.gradle.kts`; Create `README.md`

- [ ] **Step 1:** `app/build.gradle.kts` — 환경변수 `KEYSTORE_FILE`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD` 가 있으면 release 서명, 없으면 debug 키로 서명. `versionName` 은 태그에서.
- [ ] **Step 2:** `build.yml` 릴리스 잡 — `v*` 태그에서 비밀값 `KEYSTORE_BASE64` 를 파일로 풀어 `assembleRelease`, `MangaTranslate-<tag>.apk` 를 GitHub Release 에 첨부.
- [ ] **Step 3:** `README.md`(한국어) — 설치 방법(릴리스에서 APK 받기), DeepL 키 발급과 입력, 알려진 한계(설계서 9절).
- [ ] **Step 4:** 로컬에서 `./gradlew :app:assembleRelease` 통과 확인(디버그 키 서명), Commit.
- [ ] **Step 5:** 저장소에 올리고 CI 초록 확인 후 `v0.1.0` 태그.
