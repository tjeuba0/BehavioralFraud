# AGENTS.md — BehavioralFraud

> Instructions cho các AI agent (Codex CLI, v.v.) khi làm việc trong repo này.
> Claude Code dùng `CLAUDE.md`; hai file mô tả cùng dự án.

## Ngôn ngữ

**Luôn phản hồi bằng tiếng Việt** — bao gồm cả output review code, giải thích,
tóm tắt và mô tả finding. Giữ nguyên tiếng Anh cho: định danh code, tên
file/hàm/biến, lệnh shell, và trích dẫn log/error.

## Context dự án

- POC Android phát hiện gian lận hành vi (Kotlin, Compose, single-module `app`).
- **Đọc trước khi làm**: `docs/tasks.md` (task registry) rồi `README.md`.
- Hai product flavor: `production` (không có đường raw upload) và `study`
  (spool + upload raw session; appId suffix `.study`).
- Feature vector đang ở **schema v2**: mọi feature độ dài màn hình chuẩn hoá
  px→dp. Đừng trộn vector v1 (px) với v2 (dp).

## Quy ước

- Chạy `./gradlew testProductionDebugUnitTest testStudyDebugUnitTest` sau thay
  đổi đáng kể; giữ baseline test xanh.
- Không thêm framework nặng (Hilt/Retrofit) — giữ POC tối giản.
- Không lưu raw behavioral data quá phạm vi một session ở production flavor.
