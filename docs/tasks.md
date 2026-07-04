# Task Registry — BehavioralFraud

> Registry được CLAUDE.md yêu cầu đọc đầu tiên trước mọi task. Task cũ (TASK-011..031)
> đã hoàn thành trước khi registry này tồn tại — xem git log / `CODEBASE-SCAN-2026-07-04.md`.
>
> **Baseline verified 2026-07-04 @ `daa693e`**: `./gradlew test assembleDebug` → 365 test pass
> (0 fail, 0 skip), APK build OK.

## Batch hiện tại: Study Instrumentation (plan: `.agent/plan.md`)

Mục tiêu: mỗi behavioral session tự gán nhãn được (impostor = hệ quả logic
`operatorId != targetProfileUserId`) và tái tính được (raw event stream + golden fixtures).

| Task | Tên | Status | Scope | Depends |
|------|-----|--------|-------|---------|
| TASK-032 | SessionMetadata + sessionId UUID đầy đủ + schemaVersion | DONE | BehavioralModels, BehavioralCollector, BackendClient, TransferOrchestratorViewModel | — |
| TASK-033 | px→dp + schemaVersion=2 + đồng bộ rule engine | DONE | FeatureComputation, BehavioralModels (rename 2 field Px), LocalScorer (threshold /3.0 @ ref density 3.0), ProfileRepository (schema guard) | 032 |
| TASK-034 | Nanos timestamp cho raw event | DONE | 4 event model + BehavioralSession (`eventTimeNanos`), collector dùng hardware timestamp / elapsedRealtimeNanos | 032 |
| TASK-035 | Flavor `study` + raw upload + spool-to-disk | DONE | build.gradle.kts (flavors), RawSessionSink (2 source set), BackendClient.uploadRawSession (gzip), orchestrator hook, redact TransactionInfo | 032 |
| TASK-036 | Màn Study Session (Dev Menu) | DONE | StudySessionConfig one-shot, StudySessionScreen, route `dev/study-session` gated STUDY_MODE, study path trong orchestrator | 032, 035 |
| TASK-037 | Golden fixtures + parity test | DONE | `fixtures/` 3 kịch bản (normal / paste_heavy / bot_like), FixtureParityTest, README cho team AI | 033, 034 |
| TASK-038 | Touch capture cho flow chính | DONE | `Modifier.behavioralTouchCapture`; gắn Recipient/Form/Otp; touch nanos suy từ `eventTime` | 035, 037 |

## Codex review follow-ups (đã xử lý)

- **Finding 1 (touch rỗng ở flow chính)** → TASK-038: flow chính chỉ nối text/focus, chưa
  nối touch → mọi raw session study thiếu touch/micro-biometrics. Đã nối qua interop filter.
- **Finding 2 (spool sau backend)** → chuyển `RawSessionSink.submit` lên TRƯỚC nhánh
  enroll/verify: process chết giữa timeout backend không còn mất session one-shot.
- **Finding 3 (casing ID sai nhãn)** → `StudySessionSpec.of` canonical hoá (trim+uppercase);
  UI guard và `isImpostorLabel` nhất quán.
- **Finding 4 (touch nanos = giờ xử lý)** → gộp vào TASK-038: `eventTimeNanos = eventTime * 1e6`.
- Session end-time parity + schema guard (vòng review trước) → đã fix, có regression test.

## Phối hợp backend (ngoài repo)

1. Nhận `session_id` + `metadata` trong `/profile/enroll`, `/risk/score` (TASK-032).
2. `POST /session/{session_id}/raw` + middleware giải nén gzip request (TASK-035 — FastAPI KHÔNG tự giải nén).
3. `risk_rule_engine.py`: threshold px→dp, khớp từng số với `LocalScoreRules` (TASK-033).
4. Rename field: `avg_tap_precision_offset_px` → `_dp`, `avg_inter_tap_velocity_px_per_ms` → `_dp_per_ms` (TASK-033).

## Task đã hoàn thành trước registry (tham khảo)

TASK-011..017 (design system + Home iPay) · TASK-018..025 (transfer flow + silent pipeline +
Dev Menu + E2E smoke) · TASK-026..031 (GPS spoof, 5 sensor mới, touch micro-biometrics,
Session Inspector, rule engine mirror BE, E2E fraud-scenario) · FR-CL-05..16 (feature-vector engine).
