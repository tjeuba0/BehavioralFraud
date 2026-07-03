# Implementation Plan — Study Instrumentation (TASK-032 → TASK-037)

> **Mục tiêu duy nhất của batch**: mỗi behavioral session sinh ra từ giờ phải **tự gán nhãn được** (genuine/impostor suy ra từ metadata, không ai điền tay) và **tái tính được** (raw event stream đầy đủ + golden fixtures để team AI recompute feature phía server).
>
> Level 3 (cross-area, >5 file, đụng behavioral collection + storage). Feature freeze: **không** thêm feature/sensor mới.
>
> **Baseline đã verify 2026-07-04 @ `daa693e`**: `./gradlew test assembleDebug` → 365 test pass (0 fail, 0 skip), APK build OK. Mọi task phải giữ trạng thái xanh này.

---

## Quy tắc chung cho agent thực thi

1. Mỗi task một branch `feat/task-0XX-<slug>` (theo pattern sẵn của repo), PR riêng.
2. Batch ≤ 6 file mỗi iteration (rule trong CLAUDE.md).
3. Sau mỗi task chạy `./gradlew test assembleDebug` (từ TASK-035 trở đi: `./gradlew test assembleProductionDebug assembleStudyDebug`). Fail → sửa trước khi sang task kế.
4. Không thêm Hilt/Retrofit/framework mới. Wiring thủ công như hiện tại.
5. Không đổi cách tính feature on-device trên wall-clock ms (trừ đúng phần px→dp của TASK-033) — golden fixtures phụ thuộc điều này.
6. Kotlin style, file < 500 dòng, `safeClickable`, Channel cho one-shot event — theo CLAUDE.md.

**Thứ tự bắt buộc**: STEP-0 → 032 → 033 → 034 → 035 → 036 → 037. (033 và 034 có thể hoán đổi; 035/036 phụ thuộc 032; 037 phụ thuộc 033+034.)

**Ước lượng**: ~6,5–8,5 dev-day. Phần lớn rủi ro nằm ở TASK-033 (test fallout) và TASK-035 (flavor mới).

---

## STEP-0 — Tạo task registry (0,5h)

`docs/tasks.md` được CLAUDE.md yêu cầu đọc đầu tiên nhưng **chưa tồn tại trong repo**. Tạo file với bảng: TASK-ID · Tên · Status · Scope 1 dòng · Dependencies, điền TASK-032..037 từ plan này (status `TODO`), và ghi chú baseline: *"365 test pass @ daa693e, 2026-07-04"*. Cập nhật status khi làm xong từng task.

---

## TASK-032 — SessionMetadata + sessionId đầy đủ + schemaVersion (nền tảng, ~1–1,5 ngày)

Mọi task sau phụ thuộc task này.

### Files (5)
1. `app/src/main/java/com/poc/behavioralfraud/data/model/BehavioralModels.kt`
2. `app/src/main/java/com/poc/behavioralfraud/data/collector/BehavioralCollector.kt`
3. `app/src/main/java/com/poc/behavioralfraud/network/BackendClient.kt`
4. `app/src/main/java/com/poc/behavioralfraud/ui/screens/transfer/TransferOrchestratorViewModel.kt`
5. `app/src/test/java/.../SessionMetadataTest.kt` (mới)

### Thay đổi

**BehavioralModels.kt** — thêm (không sửa field nào trong 95 field hiện có):

```kotlin
enum class SessionType { GENUINE_ENROLL, GENUINE_VERIFY, IMPOSTOR_TRIAL, ATTACK_SCRIPT, PRODUCTION }

enum class StudyCondition { SITTING, STANDING, WALKING, LYING, NON_DOMINANT_HAND, ONE_HANDED, ON_TABLE }

data class SessionMetadata(
    val sessionId: String,               // UUID đầy đủ, sinh tại startSession
    val schemaVersion: Int,              // = FEATURE_SCHEMA_VERSION lúc thu
    val sessionType: SessionType,
    val operatorId: String,              // ai đang cầm máy
    val targetProfileUserId: String,     // profile đem ra đối chiếu
    val conditions: List<StudyCondition>,
    val appVersion: String,              // BuildConfig.VERSION_NAME
    val deviceModel: String,
    val screenDensityDpi: Int,
    val eventCounts: Map<String, Int>,
) {
    // Nhãn impostor là HỆ QUẢ LOGIC, không phải trường tự điền — bất biến của thiết kế.
    val isImpostorLabel: Boolean get() = operatorId != targetProfileUserId
}

const val FEATURE_SCHEMA_VERSION = 1   // TASK-033 bump lên 2 khi px→dp
```

`conditions` là **enum, không phải String tự do** — 2 operator không được gõ 2 kiểu.

**BehavioralCollector.kt**:
- `sessionId = UUID.randomUUID().toString().take(8)` (dòng ~189) → bỏ `.take(8)`, dùng UUID đầy đủ. Grep test trước để chắc không có assert độ dài 8.
- Thêm `fun getSessionId(): String`.
- `collectDeviceContext()` (dòng ~580): capture thêm `displayMetrics.densityDpi` (Int) và expose qua getter — `SessionMetadata.screenDensityDpi` lấy từ đây.
- `getEventCounts()` **đã tồn tại** (dòng 630) — dùng lại nguyên trạng, không viết mới.

**BackendClient.kt** — `enrollSession()` và `verifyTransaction()` nhận thêm param `metadata: SessionMetadata`, chèn vào body:

```kotlin
val body = JsonObject().apply {
    addProperty("user_id", userId)
    addProperty("session_id", metadata.sessionId)
    add("metadata", gson.toJsonTree(metadata))
    add("session_features", gson.toJsonTree(features))
}
```

Gson đã set `LOWER_CASE_WITH_UNDERSCORES` — snake_case tự động. Lưu ý: `isImpostorLabel` là computed property, Gson không serialize get-only property của Kotlin — OK, BE tự suy từ operator/target.

**TransferOrchestratorViewModel.kt** — trong `runVerificationPipeline()` (dòng ~155), build metadata trước khi enroll/verify. Ở task này chưa có study config, dùng default:

```kotlin
private fun buildMetadata(): SessionMetadata = SessionMetadata(
    sessionId = collector.getSessionId(),
    schemaVersion = FEATURE_SCHEMA_VERSION,
    sessionType = SessionType.PRODUCTION,
    operatorId = USER_ID,
    targetProfileUserId = USER_ID,
    conditions = emptyList(),
    appVersion = BuildConfig.VERSION_NAME,
    deviceModel = Build.MODEL ?: "",
    screenDensityDpi = collector.getScreenDensityDpi(),
    eventCounts = collector.getEventCounts(),
)
```

Truyền metadata vào cả `silentEnroll` lẫn `silentVerify`.

### Test & acceptance
- `SessionMetadataTest`: (a) serialize ra snake_case đúng; (b) `isImpostorLabel` = true khi operator ≠ target, false khi bằng.
- Mở rộng `BackendClientTest` (MockWebServer): request body enroll + verify chứa `session_id` và `metadata`.
- Gate: `./gradlew test assembleDebug` xanh, 365+ test.

---

## TASK-033 — px→dp + schemaVersion=2 + đồng bộ rule engine (~1,5–2 ngày)

⚠️ Task rủi ro nhất. **px→dp bắt buộc kéo `LocalScorer` vào scope** — threshold rule engine đang tính bằng px (`LocalScorer.kt:32`), giữ nguyên sẽ bắn nhầm người thật thành bot trên dữ liệu dp. Phải đổi đồng bộ với backend `risk_rule_engine.py` (mirror của TASK-030).

### Files
1. `data/collector/FeatureComputation.kt`
2. `data/model/BehavioralModels.kt` (rename 2 field)
3. `data/scorer/LocalScorer.kt`
4. `data/repository/ProfileRepository.kt` (schema guard)
5. Test: `EnhancedFeaturesTest`, `LocalScoreRulesTest`, và mọi test assert giá trị px (grep `Px\b|centroid|spread|velocity` trong `app/src/test`) — dự kiến vỡ hàng chục assertion, đây là phần tốn công nhất.

### Thay đổi

**Feature chuyển px → dp** (chia cho `displayMetrics.density`, đã được luồn sẵn vào `computeTouchMicroBiometrics`; luồn thêm vào các hàm còn thiếu):

| Feature | Đơn vị cũ | Đơn vị mới |
|---|---|---|
| `touchCentroidX/Y`, `touchSpreadX/Y` | px | dp |
| `avgSwipeLength` | px | dp |
| `avgSwipeVelocity` | px/s | dp/s |
| `avgTapPrecisionOffsetPx` → **rename `avgTapPrecisionOffsetDp`** | px | dp |
| `tapPrecisionStdDev` | px | dp |
| `avgInterTapVelocityPxPerMs` → **rename `avgInterTapVelocityDpPerMs`** | px/ms | dp/ms |
| `interTapVelocityStdDev` | px/ms | dp/ms |

Rename 2 field có "Px" trong tên (schema không được nói dối về đơn vị). JSON key đổi theo (`avg_tap_precision_offset_dp`, `avg_inter_tap_velocity_dp_per_ms`) — BE phải update model cùng lúc (xem mục Backend cuối file).

**LocalScorer.kt** — đổi threshold theo reference density 3.0 (giữ nguyên semantics trên máy density 3x, là loại máy study dùng):

```kotlin
// Trước                                      // Sau
TAP_PRECISION_OFFSET_MAX_PX = 2.0        →    TAP_PRECISION_OFFSET_MAX_DP = 0.67
(threshold std px nếu có, /3 tương tự)   →    ... = cũ / 3.0
VELOCITY_STD_MAX = 0.005                 →    VELOCITY_STD_MAX_DP_PER_MS = 0.00167
```

Ghi comment: *"Converted from px thresholds at reference density 3.0 — TODO recalibrate từ dữ liệu study."* Giá trị này phải **khớp từng số** với PR sửa `risk_rule_engine.py` phía BE. Thuật toán z-score **không đổi** (tự nhất quán khi enrollment + verify cùng đơn vị).

**ProfileRepository.kt** — schema guard chống trộn profile v1 (px) với session v2 (dp):

```kotlin
// init hoặc trước mỗi read: nếu prefs["schema_version"] != FEATURE_SCHEMA_VERSION
// → clearAll() + ghi version mới + log warning
```

**BehavioralModels.kt** — `FEATURE_SCHEMA_VERSION = 2`.

### Acceptance
- Toàn bộ test xanh sau khi update assertion (đổi expected value theo dp, không nới tolerance để "cho qua").
- `grep -rn "OffsetPx\|PxPerMs" app/src` → 0 kết quả.
- Bảng threshold mới ghi vào PR description để đối chiếu với PR backend.

---

## TASK-034 — Nanos timestamp cho raw event (~0,5 ngày)

Hiện tại **mọi** raw event stamp bằng `System.currentTimeMillis()` tại thời điểm handler nhận (`BehavioralCollector.kt:115,132,298`) — wall clock, nhảy giờ được, và vứt mất hardware timestamp của sensor. Server muốn tái tính inter-event chính xác cần monotonic nanos.

### Files (2): `BehavioralModels.kt`, `BehavioralCollector.kt`

### Thay đổi
- Thêm `val eventTimeNanos: Long = 0L` vào `TouchEvent`, `TextChangeEvent`, `SensorEvent`, `NavigationEvent` (default 0L → mọi test/call-site cũ compile nguyên trạng).
- Thêm `startTimeNanos`/`endTimeNanos` (default 0L) vào `BehavioralSession`.
- Collector:
  - Sensor: dùng `event.timestamp` của `android.hardware.SensorEvent` (chính là `elapsedRealtimeNanos` đo tại thời điểm lấy mẫu — chính xác hơn thời điểm handler delivery).
  - Touch/text/nav: `SystemClock.elapsedRealtimeNanos()`.
- **KHÔNG** đụng vào feature computation — field `timestamp` (wall-clock ms) giữ nguyên vai trò, feature vẫn tính trên nó. Nanos chỉ *thêm vào* raw stream cho phân tích. Nếu đổi, golden fixtures TASK-037 sẽ lệch giữa on-device và server.

### Acceptance
- Test cũ xanh không sửa (nhờ default 0L).
- Test mới: nanos được populate và đơn điệu tăng trong một session.

---

## TASK-035 — Flavor `study` + raw upload + spool-to-disk (~1,5 ngày)

### Files
1. `app/build.gradle.kts`
2. `app/src/production/java/.../data/study/RawSessionSink.kt` (mới — no-op)
3. `app/src/study/java/.../data/study/RawSessionSink.kt` (mới — impl thật)
4. `network/BackendClient.kt`
5. `ui/screens/transfer/TransferOrchestratorViewModel.kt`
6. Test: `RawSessionSinkTest` (chạy trong study variant)

### Thay đổi

**build.gradle.kts**:

```kotlin
flavorDimensions += "mode"
productFlavors {
    create("production") { dimension = "mode"; buildConfigField("boolean", "STUDY_MODE", "false") }
    create("study")      { dimension = "mode"; buildConfigField("boolean", "STUDY_MODE", "true")
                           applicationIdSuffix = ".study" }
}
```

Build command đổi thành `assembleProductionDebug` / `assembleStudyDebug` — **cập nhật mục Build Commands trong CLAUDE.md** cùng PR.

**RawSessionSink** — cùng FQN ở 2 source set (đây chính là cơ chế "production build không có code path raw upload"):
- `src/production/`: `suspend fun submit(...) { /* no-op */ }`, `fun pendingCount() = 0`.
- `src/study/`: pipeline **spool-first**:
  1. Build payload `{session_id, metadata, session}` — trong đó `session` là `collector.getSession(...)` với **`TransactionInfo` đã redact** (3 field = `""`). Lý do: session model nhúng nội dung thật của số TK/số tiền/note — trái nguyên tắc chỉ-lưu-lengthDelta, không được đưa lên raw store.
  2. Gzip bytes → ghi `context.filesDir/raw_sessions/<sessionId>.json.gz` **trước**.
  3. Upload; server 2xx → xoá file. Fail → giữ file (dữ liệu study là một-lần-duy-nhất, mất là mất luôn).
  4. `retryPending()` — upload lại mọi file còn trong spool; gọi khi mở Study screen (TASK-036).

**BackendClient.kt** — thêm:

```kotlin
suspend fun uploadRawSession(sessionId: String, gzippedJson: ByteArray)
// POST {base}/session/{sessionId}/raw
// Content-Type: application/json · Content-Encoding: gzip · body = gzippedJson
```

Pre-gzip bytes (không dùng interceptor tự nén) — cùng một mảng byte vừa là file spool vừa là body gửi đi, một đường code duy nhất. Dung lượng dự kiến ~15–20k sensor sample/session ≈ 1–2 MB JSON thô, sau gzip ~100–300 KB. **KHÔNG log body** của request này (pattern log body hiện tại trong BackendClient sẽ xả 1–2MB vào logcat).

**Orchestrator** — cuối `runVerificationPipeline()`: gọi `rawSessionSink.submit(...)`. Lỗi upload không được chặn navigation (pipeline đã chạy sau NavigateToSuccess, giữ nguyên).

### Acceptance
- `./gradlew test assembleProductionDebug assembleStudyDebug` xanh.
- Test study variant (MockWebServer): server 500 → file spool tồn tại; retry với server 200 → file bị xoá; payload giải nén ra đúng JSON và `transaction` đã redact.
- Production variant: sink là no-op (không có OkHttp call).

---

## TASK-036 — Màn Study Session trong Dev Menu (~1–1,5 ngày)

### Files
1. `ui/navigation/AppRoutes.kt` — thêm `DEV_STUDY_SESSION = "dev/study-session"`
2. `ui/screens/dev/StudySessionScreen.kt` (mới — file riêng, DevMenuScreens.kt đã 824 dòng)
3. `ui/screens/dev/DevMenuScreens.kt` — thêm entry, gate bằng `BuildConfig.STUDY_MODE`
4. `MainActivity.kt` — đăng ký route
5. `data/study/StudySessionConfig.kt` (mới) — singleton holder (POC, không DI)
6. `ui/screens/transfer/TransferOrchestratorViewModel.kt` — study path

### Thay đổi

**StudySessionConfig** — object giữ config hiện hành (nullable). **One-shot**: orchestrator consume xong 1 session thì tự clear về null → session tiếp theo không config lại sẽ là PRODUCTION/default, tránh dán nhầm nhãn của participant trước sang participant sau. Đây là quy tắc vệ sinh nhãn quan trọng nhất của màn này.

**StudySessionScreen** — form: operatorId (dropdown P01–P25 + ô custom), targetProfileUserId (cùng kiểu), sessionType (radio; auto-suggest: operator == target → GENUINE_ENROLL/VERIFY, khác → IMPOSTOR_TRIAL; ATTACK_SCRIPT chọn tay), conditions (multi-select chip từ enum `StudyCondition`), hiển thị **số file spool đang chờ + nút "Sync"** (gọi `RawSessionSink.retryPending()`), nút "Bắt đầu phiên study" → set config → về Home. Dùng `safeClickable`, string tập trung, theo IPay components sẵn có.

**Orchestrator study path** — trong `runVerificationPipeline()`:

```
config = StudySessionConfig.consume()          // null → giữ nguyên đường cũ (production)
config != null:
  - metadata build từ config (thay cho default PRODUCTION)
  - sessionType == GENUINE_ENROLL → backendClient.enrollSession(config.targetProfileUserId, ...)
  - ngược lại → profile = backendClient.getProfile(config.targetProfileUserId)   // từ BE, KHÔNG local
                profile == null → ghi VerificationRecord lỗi "no profile for target", KHÔNG fallback
                profile != null → backendClient.verifyTransaction(target, features, profile)
  - KHÔNG đọc/ghi ProfileRepository local, KHÔNG LocalScorer fallback
    (study nhiều người chung 1–2 máy — local profile 1-profile/máy vô nghĩa; backend fail thì
     raw đã nằm trong spool, session vẫn cứu được)
```

Nhánh enroll-vs-verify ở study mode do **sessionType quyết định**, không phải null-check local profile như dòng 167 hiện tại (đường production giữ nguyên logic cũ).

### Acceptance
- Unit test orchestrator: (a) config GENUINE_ENROLL → gọi enroll với userId = target; (b) IMPOSTOR_TRIAL → getProfile(target) + verify, không đụng ProfileRepository; (c) consume xong config = null; (d) không có config → behavior cũ y nguyên (test hiện có pass).
- Production flavor: entry Study Session không hiển thị.

---

## TASK-037 — Golden fixtures (~1 ngày)

Cơ chế parity với team AI: fixture là *đặc tả thực thi được*, Kotlin client là reference implementation.

### Files
1. `app/src/test/java/.../FixtureParityTest.kt` (mới)
2. `fixtures/raw_events_{normal,paste_heavy,bot_like}.json` + `fixtures/expected_features_{...}.json` (commit vào repo)
3. `fixtures/README.md`

### Thay đổi
- 3 kịch bản, timestamp **hardcode deterministic** (không `System.currentTimeMillis()` trong fixture):
  - `normal` — gõ nhịp người thật, có deletion, swipe.
  - `paste_heavy` — lengthDelta ≥ 3 nhiều lần.
  - `bot_like` — tap offset ~0, inter-tap velocity zero-variance (phải trigger rule bot của TASK-033 — dùng luôn làm test threshold mới).
- Generator: test function (ignored by default, chạy tay khi cần regenerate) build raw events → gọi các hàm `FeatureComputation`/`AdvancedFeatureComputation` → dump 2 file JSON. `schemaVersion: 2` pin trong file.
- `FixtureParityTest` (chạy trong suite bình thường): load raw fixture → compute → so `expected_features` từng field, tolerance 1e-6. Client tự chứng minh nó khớp spec của chính nó; team AI chạy đúng fixture này qua bản Python.
- `README.md`: định nghĩa từng event type + trường bắt buộc, **clock semantics** (`timestamp` = wall-clock ms — feature tính trên trường này; `eventTimeNanos` = monotonic, cho phân tích), density của fixture, đơn vị dp theo schema v2.

### Acceptance
- `FixtureParityTest` xanh trong `./gradlew test`.
- Bàn giao được: người ngoài chỉ cần thư mục `fixtures/` là viết được bản Python và tự chấm đúng/sai.

---

## Backend (ngoài repo — làm song song, phối hợp với BE)

| # | Việc | Gắn với | Lưu ý |
|---|---|---|---|
| 1 | Nhận `session_id` + `metadata` trong `/profile/enroll` và `/risk/score` | TASK-032 | Pydantic mặc định ignore extra field → client deploy trước được, nhưng phải thêm model để **lưu** metadata |
| 2 | `POST /session/{session_id}/raw` ghi thẳng file/JSONB | TASK-035 | **FastAPI/uvicorn KHÔNG tự giải nén request gzip** — bắt buộc middleware giải nén `Content-Encoding: gzip`, nếu quên thì session study đầu tiên fail ngay |
| 3 | `risk_rule_engine.py`: threshold px → dp | TASK-033 | Khớp từng số với bảng trong TASK-033; merge cùng đợt với PR client |
| 4 | Model field rename: `avg_tap_precision_offset_px` → `_dp`, `avg_inter_tap_velocity_px_per_ms` → `_dp_per_ms` | TASK-033 | Cùng PR với #3 |
| 5 | Join raw ↔ feature theo `session_id` | TASK-032/035 | Schema lưu trữ tuỳ BE, chỉ cần join được |

---

## KHÔNG đụng vào (feature freeze)

- Feature set — không thêm/bớt feature nào ngoài rename+đổi đơn vị của TASK-033 (selection làm từ dữ liệu, không từ code).
- Legacy `TransferScreen` / `TransferViewModel` / `ProfileScreen` / route `*_LEGACY` — nợ kỹ thuật thật nhưng không chặn study.
- Thuật toán z-score của `LocalScorer` — chỉ đổi threshold const.
- Sensor mới, permission mới.
- UI luồng chuyển tiền production-feel (participant phải thấy đúng trải nghiệm hiện tại).

## Ghi chú protocol study (không phải code — đưa vào tài liệu vận hành)

- **1–2 thiết bị chung cho tất cả participant** (tránh model học device thay vì người). Counterbalance thứ tự để session của một người không dồn thành một khối thời gian.
- Nhập liệu **không dấu** trong kịch bản ("NGUYEN VAN A", số tiền bằng chữ số) — né false positive `isPaste ≥ 3` với Telex/VNI. Không thêm cờ IME composing ở giai đoạn này.
- Trước ngày thu: build `studyDebug`, xoá app data (schema guard TASK-033 cũng tự wipe profile v1), kiểm tra `BACKEND_BASE_URL`, chạy thử 1 session GENUINE_ENROLL + 1 IMPOSTOR_TRIAL và xác nhận raw xuất hiện phía BE.
