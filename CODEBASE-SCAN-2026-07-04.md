# BehavioralFraud — Codebase Scan / Thống kê hiện trạng

> Sinh trực tiếp từ **source code** (không đọc tài liệu `.md` cũ). Ngày quét: 2026-07-04 · Branch: `main` · HEAD: `daa693e`.

---

## 1. Tổng quan

Android POC (`com.poc.behavioralfraud`) — thu thập **behavioral biometrics** trong luồng chuyển tiền của một app iPay clone, trích xuất **feature vector** rồi gửi lên backend FastAPI để chấm **risk score**. Mục tiêu: chứng minh cùng một giao dịch nhưng người khác thao tác → phát hiện được.

| | |
|---|---|
| Ngôn ngữ | Kotlin, JVM 11 |
| UI | Jetpack Compose + Material3, single-Activity + Navigation Compose |
| Min/Target SDK | 26 / 34 |
| Kiến trúc | MVI + Clean Arch rút gọn, **không** DI framework (wiring thủ công) |
| Backend | FastAPI (**ngoài repo** — chỉ có client) |

---

## 2. Số liệu tổng

| Chỉ số | Giá trị |
|---|---:|
| Kotlin file (main) | **42** |
| Kotlin file (test) | **12** |
| LOC main | **12,008** |
| LOC test | **8,615** |
| Tỉ lệ test:code | **0.72 : 1** |
| `@Composable` | **169** |
| `data class` | **43** |
| `enum class` | **14** |
| `object` | **47** |
| `sealed` | **2** |
| `@Test` (số test case) | **365** |
| Drawable/XML resource | **48** |
| Commit | **96** (Vandz 59 · tjeuba0 41 · Claude 1) |
| Khoảng thời gian | 2026-02-20 → 2026-05-02 (~2,5 tháng) |
| Feature branch đã merge | **~40** |

---

## 3. Cấu trúc & LOC theo file

### Data layer (lõi fraud detection)
| File | LOC | Vai trò |
|---|---:|---|
| `collector/BehavioralCollector.kt` | 634 | Thu raw event: touch / text / 7 sensor / nav + call/bg/screenshot/mock-location |
| `collector/FeatureComputation.kt` | 547 | Pure extractor: base + Phase 1 + ext-sensor + micro-biometrics |
| `collector/AdvancedFeatureComputation.kt` | 168 | Phase 3: tap×accel correlation, idle motion, correction pattern |
| `model/BehavioralModels.kt` | 285 | Toàn bộ data class (**95** feature fields, **22** profile fields) |
| `scorer/LocalScorer.kt` | 206 | Z-score anomaly **+** `LocalScoreRules` (mirror backend) |
| `repository/ProfileRepository.kt` | 182 | Lưu profile / enrollment / verification history (SharedPreferences) |
| `mock/MockData.kt` | 85 | 20 bank VN, recipient, hạn mức Napas |

### Network
| File | LOC | Vai trò |
|---|---:|---|
| `network/BackendClient.kt` | 201 | OkHttp + Gson, 3 endpoint, **không** chứa prompt/LLM |

### UI — screens
| File | LOC |
|---|---:|
| `ui/screens/HomeIPayScreen.kt` | 1,792 |
| `ui/screens/dev/DevMenuScreens.kt` | 824 |
| `ui/screens/transfer/TransferFormScreen.kt` | 790 |
| `ui/screens/DesignSystemPreviewScreen.kt` | 666 |
| `ui/screens/transfer/TransferSuccessScreen.kt` | 487 |
| `ui/screens/transfer/OtpScreen.kt` | 443 |
| `ui/screens/transfer/RecipientScreen.kt` | 399 |
| `ui/screens/transfer/TransferOrchestratorViewModel.kt` | 323 |
| `ui/screens/TransferScreen.kt` *(legacy)* | 301 |
| `ui/screens/TransferResultViews.kt` | 245 |
| `ui/screens/ProfileScreen.kt` *(legacy)* | 173 |
| `ui/screens/TransferViewModel.kt` *(legacy)* | 154 |
| `ui/screens/transfer/AmountFormatter.kt` | 94 |

### UI — component library (12 component IPay + safeClickable)
`IPayButton` · `IPayTextField` · `IPayTopBar` · `IPayCard` · `IPayChip` · `IPayAlertBanner` · `IPayBottomSheet` · `IPayToggle` · `IPaySelection` · `IPayHorizontalTabs` · `IPayBadge` · `IPayScreenBackground` · `SafeClickable`

### Design system (token hoá đầy đủ)
`theme/`: `Color` (357 LOC) · `Typography` · `Spacing` · `Shape` · `Stroke` · `Elevation` · `Theme`

---

## 4. Feature inventory — **95 behavioral feature** (điểm nhấn)

Trải qua nhiều đợt mở rộng, gom theo mã yêu cầu trong code:

| Nhóm | Số feature | Ví dụ tiêu biểu |
|---|---:|---|
| **Base** (POC gốc) | 25 | inter-char delay avg/std/max/min, pasteCount, touch size/duration, swipe velocity, gyro/accel stability XYZ, per-field delay, deletion ratio, fieldFocusSequence, timeToFirstInput |
| **Phase 1 · FR-CL-05** | 25 | typingSpeedTrend (hồi quy tuyến tính), burstCount, touch centroid/spread, dominantSwipeDirection, pitch/roll + stdDev, orientationChangeRate, inactivityGap, fieldRevisit/backtracking |
| **Phase 2 · FR-CL-06** | 17 | isCallActive/callStarted, backgroundSwitchCount, hesitationCategory (RUSHED/HESITANT/NORMAL), sessionHour/DayOfWeek, timeSinceLastSession, device model/screen/battery, multiTouchCount |
| **Phase 3 · FR-CL-07** | 7 | avgTapAccelSpike, avgTapRecoveryMs, idleGyroRMS, idleAccelJitter, correctionSame/Different, screenshotDuringInput |
| **FR-CL-10** | 2 | decisionTimeOverLimitMs (do dự khi vượt hạn Napas), otpPasted |
| **FR-CL-11** | 1 | mockLocationDetected (GPS spoofing) |
| **FR-CL-12** | 12 | magnetometer XYZ+magnitude, light avg/std lux, proximityNearRatio, linearAccel XYZ, rotationVector pitch/roll stdDev |
| **FR-CL-13** | 6 | avgTapPrecisionOffsetPx (lệch tâm ô lưới 50dp), interTapVelocity, dominantHandSide (LEFT/RIGHT/AMBIGUOUS), tapJitterPostDownMs |

**Privacy-by-design**: chỉ lưu `lengthDelta`, **không bao giờ** đọc nội dung text; location read-only; degrade êm khi thiếu permission.

---

## 5. Sensor coverage — 7 loại (đều đã wire trong collector)

`ACCELEROMETER` · `GYROSCOPE` · `MAGNETIC_FIELD` · `LINEAR_ACCELERATION` · `ROTATION_VECTOR` (→ quaternion→pitch/roll) · `LIGHT` · `PROXIMITY`

- Motion sensor: `SENSOR_DELAY_GAME` (~50Hz). Ambient (light/proximity): `SENSOR_DELAY_NORMAL`.
- Buffer thread-safe (`CopyOnWriteArrayList`), reuse `FloatArray` cho rotation matrix (tránh GC).

---

## 6. Pipeline dữ liệu

```
BehavioralCollector (7 sensor + touch/text/nav + call/bg/screenshot/mock-loc)
        │  startSession → buffer raw events → stopSession
        ▼
FeatureComputation / AdvancedFeatureComputation   →  95-field BehavioralFeatures
        ▼
TransferOrchestratorViewModel  (silent pipeline, KHÔNG chặn UX)
        │   profile == null ? silentEnroll : silentVerify
        ▼
BackendClient (backend-first)  ──fail──▶  LocalScorer (offline fallback)
        ▼
ProfileRepository.VerificationRecord  →  chỉ hiện trong Dev Menu
```

**"Production-feel"**: kết quả risk **không** hiển thị cho user trên Success screen — giống bank thật (im lặng). Chỉ Dev Menu (TASK-024) mới xem được.

---

## 7. Network layer — 3 endpoint

| Method | Path | Dùng cho |
|---|---|---|
| POST | `/profile/enroll` | Gửi 1 session, backend gom đủ 3 → trả profile |
| POST | `/risk/score` | Verify session hiện tại với profile |
| GET | `/profile/{userId}` | Lấy profile (404 → null) |

- Timeout 60s, Gson `LOWER_CASE_WITH_UNDERSCORES`.
- Comment rõ: *"No prompt strings, no LLM knowledge"* — client sạch, LLM (DSPy→OpenRouter) nằm ở backend. Có hẳn test `ApiKeyRemovalTest` (15) + `OpenRouterDeletionTest` (4) chốt việc **gỡ API key/OpenRouter khỏi client**.

---

## 8. Scoring — 2 tầng, đồng bộ với backend

**Rule engine** `LocalScoreRules` (TASK-030 / FR-CL-15) — mirror **chính xác** `risk_rule_engine.py` của backend (cùng weight, threshold, reason tiếng Việt):

| Rule | Weight | Trigger |
|---|---:|---|
| GPS spoofing | 30 | `mockLocationDetected` |
| Bot tap precision | 25 | offset<2px & std<1px & ≥5 touch |
| Synthetic velocity | 20 | interTapVelocityStd<0.005 & ≥5 touch |
| OTP paste violation | 20 | `otpPasted` |
| Dark anomaly | 15 | lux<10 & giờ 0–5 |

**Z-score anomaly** (`LocalScorer`): so 12 feature với phân phối enrollment, |z|>2 = bất thường. Điểm cuối = `max(rule, zScore)`; map LOW≤30 / MEDIUM≤70 / HIGH → APPROVE / STEP_UP_AUTH / BLOCK.

---

## 9. Storage

`ProfileRepository` trên SharedPreferences (Gson): `user_profile` · `enrollment_features` (list) · `verification_history` (list, **cap 100**, newest-first). Không lưu raw behavioral data quá session.

---

## 10. Điều hướng & màn hình

Route table tập trung ở `AppRoutes`. Có **luồng production-feel mới** (`transfer/*`, `dev/*`) song song **legacy POC** (`transfer`, `profile`, `design-system`) vẫn còn trong code.

```
HOME → transfer/type → recipient → form → otp → success
HOME → dev → {profile, risk-history, session, manual-override, design-system}
```

Manifest: chỉ `MainActivity` là launcher. Permission: `INTERNET`, `ACCESS_COARSE_LOCATION` (read-only, cho GPS-spoof).

---

## 11. Test coverage — 365 test / 12 file

| File test | #test | Phạm vi |
|---|---:|---|
| `EnhancedFeaturesTest` | 76 | Phase 1 (FR-CL-05) |
| `CognitiveIntentFeaturesTest` | 55 | Phase 2 (FR-CL-06) |
| `TransferViewModelTest` | 50 | ViewModel logic |
| `AdvancedMotionPatternTest` | 44 | Phase 3 (FR-CL-07) |
| `BackendClientLoggingTest` | 43 | Log HTTP |
| `BackendClientTest` | 38 | Enroll/verify/getProfile |
| `LocalScoreRulesTest` | 19 | Rule engine (TASK-030) |
| `ApiKeyRemovalTest` | 15 | Security: gỡ API key |
| `EndToEndEnrollVerifyTest` | 11 | Integration E2E |
| `EndToEndFallbackLatencyTest` | 10 | Integration fallback |
| `OpenRouterDeletionTest` | 4 | Security: gỡ OpenRouter |
| `E2ETestFixtures` | 0 | Fixture dùng chung |

Test stack: JUnit4 + MockWebServer + kotlinx-coroutines-test + MockK. **Chưa chạy** trong lần quét này (chỉ đếm tĩnh).

---

## 12. Tiến độ theo TASK (từ git log)

**Design system & UI foundation**: TASK-011..014 (component + preview) · TASK-015 (NavHost) · TASK-016 (Login + Touch ID — *sau đó có branch remove-login-flow*) · TASK-017 (Home iPay clone, Figma 100%).

**Transfer flow**: TASK-018 (type+recipient) · TASK-019 (form + orchestrator VM) · TASK-020 (over-Napas sheet) · TASK-021/022 (OTP + Success) · TASK-023 (silent pipeline) · TASK-024 (Dev Menu 5 màn) · TASK-025 (E2E smoke + otpPasted).

**Fraud signals mở rộng**: TASK-026 (GPS spoof) · TASK-027 (5 sensor mới) · TASK-028 (touch micro-biometrics) · TASK-029 (Session Inspector +21 field) · TASK-030 (rule engine mirror BE) · TASK-031 (E2E fraud-scenario acceptance).

**Feature-vector engine**: FR-CL-05 (P1) → FR-CL-06 (P2) → FR-CL-07 (P3) → FR-CL-10..16.

---

## 13. Quyết định kỹ thuật & caveat (đã note sẵn trong code)

- `isPaste = lengthDelta ≥ 3` → **false positive** với autocorrect / Telex / VNI (đã ghi chú).
- Screenshot observer bắt **mọi** ảnh ghi vào MediaStore, không chỉ screenshot (chấp nhận cho POC).
- `otpPasted` hiện luôn `false` vì iPay dùng **Soft OTP hiển thị** (không nhập tay) — field để dành cho SMS-OTP tương lai.
- Mọi feature mới **zero-default** → payload backend luôn backward-compatible.
- Emulator không có gyro/accel thật → cần **thiết bị thật**.

---

## 14. Khoảng trống / cần lưu ý khi review

1. **Backend không nằm trong repo** — chỉ có client; muốn chạy E2E thật cần dựng FastAPI riêng (`BACKEND_BASE_URL` trong `local.properties`).
2. **Code legacy còn tồn tại** song song luồng mới: `TransferScreen`/`TransferViewModel`/`ProfileScreen` + route `*_LEGACY`. `AppRoutes` ghi "sẽ xoá ở TASK-019" nhưng vẫn còn → nợ kỹ thuật cần dọn.
3. **Login đã bị gỡ** (branch `feat/remove-login-flow`) — Home là entry point, không còn màn login trong luồng chính.
4. **Chưa có CI/CD** (không thấy `.github/workflows` khi quét) — 40 branch merge thủ công qua PR.
5. **Chưa verify build/test** trong lần quét này — mới thống kê tĩnh. Nên chạy `./gradlew test` + `assembleDebug` trước khi chốt review.
```
