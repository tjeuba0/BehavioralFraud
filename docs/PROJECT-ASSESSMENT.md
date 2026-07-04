# BehavioralFraud — Đánh giá vận hành & mức độ thực tế cho Production

> Tài liệu này viết để **bạn tự quyết**, không phải để bán giải pháp. Tôi tách rõ 3 loại:
> ✅ **THẬT** (kỹ thuật vững, dùng được) · 🟡 **POC-shortcut** (chạy demo nhưng phải làm lại cho production) · 🔴 **THIẾU / ĐÁNG NGỜ** (chưa có, hoặc về mặt khoa học chưa chứng minh được).
>
> Phạm vi tôi verify được: **toàn bộ client Android** (đọc trực tiếp code). Phạm vi tôi **KHÔNG** verify được: **backend FastAPI + LLM** (nằm ngoài repo) — đây là điểm mấu chốt, nói rõ ở mục 2 và 7.

---

## 0. TL;DR — trả lời thẳng câu hỏi của bạn

**Đây KHÔNG phải "một mảng code AI vô giá trị", nhưng cũng KHÔNG phải một hệ thống chống gian lận production.**

Đúng bản chất, nó là: **một POC + công cụ thu thập dữ liệu nghiên cứu được kỹ thuật tốt ở phần client**, phục vụ mục tiêu demo "cùng giao dịch, người khác thao tác → phát hiện được" và (mới bổ sung) thu thập dữ liệu có nhãn cho một study.

- Phần **client** (thu thập hành vi, trích xuất feature, pipeline, study instrumentation): **kỹ thuật thật, đủ tốt**. Không phải code vứt đi.
- Phần **"bộ não" quyết định fraud** (LLM chấm điểm ở backend): **về mặt production là điểm yếu chí mạng** — dùng LLM chấm feature vector là cách làm cho demo, không phải fraud engine thật. Chính README cũng thừa nhận (POC = LLM → Production = ML model).
- Câu hỏi **"có bắt được gian lận thật không"** thì **hiện chưa ai trả lời được**, kể cả team — vì **chưa có dữ liệu có nhãn để đo FAR/FRR**. Đó chính xác là lý do batch study-instrumentation vừa làm tồn tại. Việc thêm nó là dấu hiệu **trưởng thành**, không phải slop.

**Kết luận một dòng:** giá trị hiện tại = *demo thuyết phục + nền tảng nghiên cứu đúng hướng*. Giá trị production = *chưa có, và con đường tới đó là cụ thể nhưng còn xa* (xem mục 9–10).

---

## 1. Hệ thống thực sự vận hành thế nào (end-to-end)

Luồng thật, theo code (không theo sơ đồ README đã cũ):

```
Home (bấm "Chuyển tiền trong nước")
  → orchestratorVm.reset() → collector.startSession()   [phiên hành vi bắt đầu ở ĐÂY]
  → Recipient (nhập STK, chọn bank)
  → Form (nhập số tiền, nội dung)
  → OTP (Soft OTP hiển thị, bấm xác nhận)
     → onOtpComplete():
        1. Điều hướng sang Success NGAY (không chặn UX)
        2. Chạy nền (Dispatchers.IO):
           - stopSession() → extractFeatures() → 95-field vector
           - [study] spool raw session xuống disk + upload
           - enroll HOẶC verify qua BackendClient
           - lưu VerificationRecord (chỉ Dev Menu thấy)
  → Success (người dùng KHÔNG thấy risk score — "production-feel")
```

**Hai chế độ:**
- **Enrollment**: 3 phiên đầu → backend gom đủ 3 → LLM sinh "behavioral profile" (một bản tóm tắt).
- **Verification**: phiên sau → so với profile → LLM/rule trả risk score 0–100 → APPROVE / STEP_UP / BLOCK.

**Điểm thiết kế đáng khen (✅):** risk score **không hiển thị cho người dùng** — giống ngân hàng thật (im lặng, chỉ dùng nội bộ). Kết quả sống trong lịch sử local, chỉ Dev Menu xem được.

**"Bộ não" nằm ở đâu:** client **sạch** — không chứa prompt, không chứa API key, không biết gì về LLM (có hẳn test `ApiKeyRemovalTest` + `OpenRouterDeletionTest` khoá việc này). Toàn bộ trí tuệ quyết định nằm ở **backend FastAPI (DSPy → OpenRouter LLM), ngoài repo này**.

---

## 2. Điểm mấu chốt: "bộ não" không nằm trong repo

Đây là điều quan trọng nhất khi bạn đánh giá:

- Repo này chỉ là **client + một bản mirror rule engine (`LocalScorer`) để fallback offline**.
- Việc **chấm điểm thật** (biến feature vector → risk score) do **LLM ở backend** làm. Tôi **không đọc được** prompt, model, cách calibrate, cách LLM "so sánh" profile.
- Hệ quả: **~50% câu hỏi "nó có hoạt động không" nằm ở một hộp đen tôi không kiểm chứng được.** Client có thể hoàn hảo mà backend vẫn vô dụng, và ngược lại.

👉 Khi bạn đánh giá, **đừng để chất lượng client đánh lừa về chất lượng hệ thống.** Phải yêu cầu xem backend riêng.

---

## 3. Kiểm tra thực tế từng tính năng (signal thật hay nhiễu?)

| Nhóm | Thu gì | Đánh giá thẳng |
|---|---|---|
| **Keystroke rhythm** (inter-char delay avg/std, burst, typing trend) | Thời điểm text thay đổi | 🟡 **Không phải keystroke thật.** Soft keyboard Android không bắn `KeyEvent` tin cậy; app dùng `onValueChange` (mức text-change, không phải từng phím). Telex/VNI/auto-correct commit nhiều ký tự một lúc → nhịp bị bóp méo. Với **một** form ngắn, số mẫu keystroke rất ít → tín hiệu mỏng. |
| **Touch / tap micro-biometrics** (size, duration, tap precision, inter-tap velocity, hand-side) | `MotionEvent` | ✅ Signal thật & mạnh về lý thuyết (kích thước ngón, vị trí chạm rất cá nhân). **Nhưng** vừa phát hiện: trước TASK-038 flow chính **không** bắt touch → đã vá. `getSize/getTouchMajor` chất lượng **rất khác nhau giữa thiết bị** → cần chuẩn hoá per-device. |
| **Sensor** (7 loại: accel, gyro, magneto, linear, rotation, light, proximity) | `SensorManager` ~50Hz | 🟡 Có cơ sở (cầm máy vs đặt bàn khác rõ). **Nhưng**: emulator không có sensor thật; giá trị phụ thuộc tư thế/đi lại → **nguồn false-positive lớn nhất** (cùng người, ngồi khác kiểu → khác hẳn). |
| **GPS spoofing** (`isFromMockProvider`) | Location read-only | ✅ Tín hiệu nhị phân rõ ràng, rẻ, đúng. Lưu ý: **emulator luôn báo mock** → nhiễu khi test máy ảo. |
| **Clipboard/paste** (`isPaste = lengthDelta ≥ 3`) | Độ dài text | 🔴 **False-positive cao** với tiếng Việt (Telex commit cụm). README/code đều thừa nhận. Chỉ dùng được nếu ép nhập không dấu. |
| **Screenshot during input** | ContentObserver | 🟡 Bắt **mọi** ảnh ghi vào MediaStore, không chỉ screenshot. Chấp nhận cho POC, sai cho production. |
| **OTP paste** (`otpPasted`) | — | 🔴 **Luôn `false`** vì iPay dùng Soft OTP hiển thị (không nhập tay). Field để dành, hiện vô dụng. |
| **Context** (giờ, thứ, background switch, call, battery, device) | OS API | 🟡 Bổ trợ hợp lý, nhưng nhiều field zero-default và chỉ có ý nghĩa khi có baseline nhiều phiên. |

**Tổng quan feature (✅ về mặt kỹ thuật):** 95 field, privacy-by-design thật (chỉ lưu `lengthDelta`, **không bao giờ** đọc nội dung text), degrade êm khi thiếu permission/sensor, buffer thread-safe. Đây là phần code **tốt thật**.

**Cảnh báo khoa học (🔴 quan trọng nhất mục này):** **95 feature ≠ 95 feature hữu ích.** Rất nhiều feature tương quan/nhiễu/zero trên một phiên form ngắn. Nếu không có bước **feature selection từ dữ liệu thật**, con số 95 dễ tạo cảm giác mạnh hơn thực chất ("feature theater").

---

## 4. Cái gì THẬT SỰ vững (✅ — công bằng mà nói)

- **Kiến trúc client**: MVI gọn, tách lớp rõ (collector / feature / scorer / network), không over-engineer. Wiring thủ công phù hợp POC.
- **Privacy-by-design ở tầng feature**: không gửi nội dung text, chỉ số liệu; redact `TransactionInfo` khỏi raw upload; location read-only. Đây là tư duy đúng.
- **Robustness thu thập**: `CopyOnWriteArrayList`, reuse buffer tránh GC, unregister sensor đúng lifecycle, degrade khi thiếu permission.
- **Study instrumentation (batch vừa làm)**: đây là phần **production-nghiêm-túc nhất**:
  - Nhãn impostor là **hệ quả logic** (`operatorId != targetProfileUserId`), không điền tay → không thể gán sai.
  - **Raw event stream + golden fixtures** cho phép tái tính phía server → kiểm chứng được, không phải hộp đen.
  - Ý thức về **device confound** (1–2 máy chung, tránh model học "điện thoại" thay vì "người").
  - **Spool-first** chống mất dữ liệu one-shot khi wifi hiện trường chập chờn.
- **Test coverage**: ~400 test, có regression cho đúng các lỗi review tìm ra. Không phải "code không test".
- **Fallback offline** (`LocalScorer`): z-score + rule engine mirror backend — có suy nghĩ về khi backend chết.

👉 Nếu ai đó bảo "toàn code AI vứt đi" thì **sai** — phần client và phương pháp study là kỹ thuật thật.

---

## 5. POC-shortcut: chạy demo được nhưng PHẢI làm lại cho production (🟡)

| Hạng mục | Hiện tại | Production cần |
|---|---|---|
| Lưu profile | SharedPreferences plaintext | Encrypted storage / server-side, per-user |
| "AI engine" | LLM chấm điểm (non-deterministic) | ML model calibrate được, đo FAR/FRR |
| Auth | **Đã gỡ login** — Home là entry, không có định danh người dùng thật | Auth thật, gắn profile với danh tính |
| Transport | HTTPS trần | Cert pinning, chống MITM |
| `userId` | Hardcode `"default_user"` | Danh tính thật per-user |
| Gzip raw | Client nén | Backend **phải** có middleware giải nén (chưa có → sẽ fail phiên study đầu) |
| Rule threshold | Quy đổi px→dp @ density 3.0, **TODO recalibrate** | Calibrate từ dữ liệu study thật |
| Legacy code | `TransferScreen`/`ProfileScreen`/route `*_LEGACY` còn song song | Dọn nợ kỹ thuật |

---

## 6. Study instrumentation vừa thêm — vì sao nó là bước ĐÚNG

Batch TASK-032..038 (+ 2 vòng sửa theo review) không thêm tính năng fraud mới — nó biến app từ "demo" thành "**thu được dữ liệu để chứng minh/bác bỏ giả thuyết**":

- Mỗi phiên **tự gán nhãn** (genuine/impostor) → có ground truth.
- Mỗi phiên **tái tính được** phía server (raw + fixtures) → team AI xây lại feature bằng Python, đối chiếu bit-cho-bit.
- Chuẩn hoá px→dp (schema v2) → so sánh được giữa thiết bị.
- Flavor `study` tách khỏi build production-feel → sạch về privacy/review.

**Đây chính là câu trả lời cho "có thực tế không": bạn chưa thể biết cho tới khi chạy study và đo.** App vừa được trang bị để làm đúng việc đó. Đó là dấu hiệu tốt.

**Nhưng lưu ý thẳng:** study này (nghe từ context: ~25 người, tuần 3) **quy mô nhỏ**. Với behavioral biometrics, 25 người là đủ để có tín hiệu sơ bộ, **không đủ** để tuyên bố độ chính xác production. Con số "99%+" trong README là **không có cơ sở** — nên xoá hoặc ghi "aspirational".

---

## 7. Đáng ngờ về mặt khoa học/kiến trúc (🔴 — phần bạn cần cân nhất)

1. **LLM làm fraud scorer là lựa chọn sai cho production.** Fraud engine thật cần model **calibrate được, xác định, đo được FAR/FRR**, chạy hàng triệu lần/ngày, chi phí/độ trễ ổn định. LLM: non-deterministic, đắt, chậm, khó audit, khó chứng minh với cơ quan quản lý. Ổn cho demo, **không** cho production. (README tự thừa nhận điều này.)

2. **Tín hiệu từ MỘT form ngắn là mỏng.** Các hệ behavioral biometrics thật (BioCatch, v.v.) dùng dữ liệu **liên tục xuyên suốt session dài, nhiều tương tác**. Ở đây chỉ có ~60–90s điền một form → ít mẫu keystroke/touch. Demo "người khác gõ" thắng vì khác biệt lớn & lộ liễu; **production thua ở false-positive** (chính chủ lúc mệt/đi bộ/tư thế khác).

3. **False-positive rate là kẻ giết người thầm lặng.** Chưa đo được (chưa có dữ liệu). Ngân hàng chặn nhầm khách thật = thảm hoạ UX/uy tín. Không có FAR/FRR thì **không có phát biểu nào về "hoạt động" là đứng được**.

4. **"Backend là hộp đen"** (mục 2) → phần lớn rủi ro nằm ở chỗ không thấy.

5. **README lệch code** → dấu hiệu tài liệu không được bảo trì; người đánh giá dễ bị nhầm về hiện trạng (11 vs 95 feature, sensor rate, sơ đồ màn hình cũ).

---

## 8. Thiếu hẳn cho production (🔴)

- **Không có dữ liệu validation/nhãn** → không có phát biểu độ chính xác nào hợp lệ. (Study sắp tới là để lấp cái này.)
- **Không CI/CD.**
- **Không consent dialog / privacy policy / data retention** — bắt buộc nếu thu behavioral data thật (GDPR/PDPA/Nghị định 13 VN).
- **Không obfuscation / anti-tampering / root-detection** cho app ngân hàng.
- **Không auth thật, không định danh người dùng.**
- **Backend middleware gzip** cho raw endpoint (chưa có → phiên study đầu sẽ fail nếu không thêm).
- **Không có xử lý model drift / cập nhật profile theo thời gian** (hành vi người thay đổi).

---

## 9. Bảng điểm production-readiness (thẳng thắn)

| Chiều | Mức | Ghi chú |
|---|---|---|
| Chất lượng code client | 🟢 8/10 | Sạch, test tốt, privacy đúng |
| Kiến trúc thu thập dữ liệu | 🟢 8/10 | Robust, degrade êm |
| Phương pháp nghiên cứu (study) | 🟢 8/10 | Self-labeling, recomputable — đúng bài |
| "AI engine" chấm điểm | 🔴 3/10 | LLM = demo, không phải fraud engine |
| Đã chứng minh hiệu quả (accuracy) | 🔴 1/10 | Chưa có dữ liệu nhãn → chưa đo được gì |
| Bảo mật / hardening | 🔴 2/10 | Không auth, storage plaintext, không pinning |
| Privacy/compliance | 🟡 4/10 | Tư duy tốt ở tầng feature, thiếu hạ tầng consent/retention |
| Vận hành (CI/CD, monitoring) | 🔴 2/10 | Chưa có |
| **Tổng thể cho production** | 🔴 **~3.5/10** | POC/nghiên cứu tốt; **chưa** production-ready |

---

## 10. Bottom line & khuyến nghị

**Nó là gì:** một POC demo thuyết phục + một công cụ thu thập dữ liệu nghiên cứu được làm tử tế. **Có giá trị thật** — để chứng minh ý tưởng với lãnh đạo và để **thu dữ liệu quyết định giả thuyết**.

**Nó không phải gì:** một hệ chống gian lận có thể bật lên production và tin tưởng. Ai nói nó "bắt được fraud" ngay bây giờ là **oversell** — chưa có số liệu nào chống lưng.

**Con đường tới "thực tế" (theo thứ tự, không nhảy bước):**
1. **Chạy study, thu dữ liệu có nhãn** (app vừa sẵn sàng cho việc này). Đây là bước quyết định — không có nó, mọi tranh luận là suy đoán.
2. **Đo separability người-với-người** trên điều kiện thực tế (ngồi/đi/tư thế khác), tính **FAR/FRR** sơ bộ. Nếu tín hiệu không tách được ở đây → dừng, giải pháp không thực tế, và bạn biết điều đó **bằng dữ liệu** thay vì cảm tính.
3. Nếu tách được: **thay LLM scorer bằng model calibrate được** (logistic/GBM/one-class), đo được, audit được.
4. **Feature selection từ dữ liệu** — cắt 95 xuống số feature thật sự có ích.
5. **Hardening production** (auth, encrypted storage, pinning, consent, CI/CD).
6. **Study quy mô lớn hơn** để có số liệu đủ mạnh phát biểu với cơ quan quản lý.

**Điều tôi khuyên bạn làm với tài liệu này:** dùng nó để đặt đúng kỳ vọng với stakeholder — *"đây là POC + nền tảng nghiên cứu đã sẵn sàng thu dữ liệu; chưa phải sản phẩm; bước tiếp theo là chạy study để biết ý tưởng có tách được tín hiệu thật không."* Như vậy trung thực và bảo vệ được uy tín kỹ thuật, thay vì hứa một fraud engine chưa tồn tại.

---

### Phụ lục — việc nên làm sớm (rẻ, tăng độ tin cậy đánh giá)
- Cập nhật README cho khớp code (11→95 feature, sensor rate, sơ đồ, xoá "99%+").
- Thêm middleware gzip backend trước ngày thu study.
- Ghi rõ trong tài liệu: "chưa có số liệu FAR/FRR" — đừng để khoảng trống bị hiểu thành "đã tốt".
