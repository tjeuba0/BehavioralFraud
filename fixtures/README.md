# Golden Fixtures — Executable Spec for Server-Side Feature Recomputation

> TASK-037. Đây là **đặc tả thực thi được** bàn giao cho team AI: bản Python
> tính feature từ raw event stream được coi là ĐÚNG khi và chỉ khi nó map mỗi
> `raw_events_<name>.json` thành đúng `expected_features_<name>.json` (dung sai
> số học 1e-6). Kotlin client là reference implementation — parity được giữ
> bởi `app/src/test/java/com/poc/behavioralfraud/fixtures/FixtureParityTest.kt`.

## Files

| Scenario | Raw input | Expected output | Điểm nhấn |
|---|---|---|---|
| `normal` | `raw_events_normal.json` | `expected_features_normal.json` | Gõ nhịp người thật 3 field, 1 typo-fix (correctionSame), tap + swipe, đủ 7 loại sensor |
| `paste_heavy` | `raw_events_paste_heavy.json` | `expected_features_paste_heavy.json` | ≥3 paste (lengthDelta ≥ 3), 1 content-replacement (correctionDifferent) |
| `bot_like` | `raw_events_bot_like.json` | `expected_features_bot_like.json` | Tap dead-center lưới 50dp, inter-tap velocity zero-variance → **phải** bắn rule bot-precision (25) + synthetic-velocity (20) = score 45 |

## Raw fixture format

```jsonc
{
  "schema_version": 2,          // FEATURE_SCHEMA_VERSION lúc sinh fixture
  "density": 2.75,              // displayMetrics.density — BẮT BUỘC cho chuẩn hoá dp
  "screen_width_px": 1080,
  "session_start_time": 1000000,  // wall-clock ms
  "session_end_time": 1033000,
  "session_hour_of_day": 14,    // context lúc startSession (passthrough)
  "session_day_of_week": 3,     // 1=Thứ 2 … 7=CN
  "touch_events": [ { "timestamp", "action", "x", "y", "size", "touch_major", "down_time", "event_time", "event_time_nanos" } ],
  "text_change_events": [ { "timestamp", "field_name", "previous_length", "new_length", "length_delta", "is_paste", "is_deletion", "event_time_nanos" } ],
  "sensor_events": [ { "timestamp", "type", "x", "y", "z", "event_time_nanos" } ],
  "navigation_events": [ { "timestamp", "event_type", "detail", "event_time_nanos" } ]
}
```

## Clock semantics (QUAN TRỌNG)

- **`timestamp` (wall-clock ms)** — mọi feature trong `expected_features` được
  tính trên trường này. Bản Python phải dùng đúng nó.
- **`event_time_nanos` (monotonic, elapsedRealtimeNanos)** — với sensor là
  hardware sampling time; với touch/text/nav là thời điểm ghi nhận. Dành cho
  phân tích inter-event chính xác về sau, KHÔNG tham gia feature v2.
- `down_time`/`event_time` của touch: clock `uptimeMillis` của MotionEvent —
  touch duration + swipe velocity tính trên `event_time`, không phải `timestamp`.

## Unit semantics (schema v2)

Mọi feature độ dài màn hình đã chuẩn hoá **dp = px / density**:
`touch_centroid_x/y`, `touch_spread_x/y`, `avg_swipe_length`,
`avg_swipe_velocity` (dp/s), `avg_tap_precision_offset_dp`,
`tap_precision_std_dev` (dp), `avg_inter_tap_velocity_dp_per_ms`,
`inter_tap_velocity_std_dev` (dp/ms).

Threshold rule engine tương ứng (mirror `risk_rule_engine.py`):
offset < **0.67dp** · std < **0.33dp** · velocity-std < **0.00167 dp/ms**
(quy đổi từ px @ reference density 3.0 — TASK-033).

## Sensor `type` values

`accelerometer` · `gyroscope` · `magnetometer` · `linear_acceleration` ·
`rotation_vector` (x=pitch rad, y=roll rad, z=azimuth) · `light` (x=lux) ·
`proximity` (x=cm, near khi < 5).

## Trường KHÔNG suy được từ raw stream

Các signal runtime Phase-2 (`is_call_active_during_session`,
`background_switch_count`, `battery_level`, `device_model`,
`screenshot_during_input`, `mock_location_detected`, `otp_pasted`, …) đứng ở
zero-default trong expected vector — chúng đến từ OS API lúc chạy thật, không
đến từ event stream. `pre_submit_hesitation_category` = `"UNKNOWN"` khi không
có profile baseline.

## Regenerate

Xoá file trong `fixtures/` rồi chạy
`./gradlew testProductionDebugUnitTest --tests "*FixtureParityTest*"` — lần
chạy đầu sinh lại file từ scenario builder, lần sau verify. Đổi cách tính
feature ⇒ bump `FEATURE_SCHEMA_VERSION` và commit fixture mới cùng PR.
