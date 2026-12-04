# Bảo mật dự án Tải Video

## Đã làm

- **Khoá ký app** được mã hoá; mật khẩu `KEYSTORE_PASSWORD` nằm trong *Settings → Secrets and variables → Actions*.
  Cất bản sao mật khẩu này ở chỗ an toàn – mất nó thì không ra được bản cập nhật cho người đã cài app.
- **Tài khoản GitHub đăng nhập bằng Google** (không có mật khẩu riêng) → bảo vệ bằng **Xác minh 2 bước của Google**:
  kiểm tra tại https://myaccount.google.com/signinoptions/twosv (phải ghi "đang bật").
- **Trang giới thiệu** đã bật: https://ktmailboxnt-nmt.github.io/TaiVideo/ (Settings → Pages, nhánh `ccr-2c22c0ec-ir6rmg`, thư mục `/docs`).
- Quy trình dựng APK chỉ chạy khi chủ dự án đẩy mã lên; người lạ đề nghị sửa (pull request) không chạy được và không đọc được mật khẩu.

## Ai sửa được dự án?

Chỉ chủ tài khoản **ktmailboxnt-nmt**. Người khác chỉ xem / sao chép được (dự án công khai).
Kiểm tra định kỳ: https://github.com/ktmailboxnt-nmt/TaiVideo/settings/access – danh sách phải trống.

## Không bắt buộc (khoá chặt thêm)

- *Settings → Rules → Rulesets → New branch ruleset*: chọn default branch, giữ **Restrict deletions** + **Block force pushes**.
- *Settings → General → Releases*: bật **Enable release immutability** (không ai thay được file APK đã đăng).

## Nếu thấy bất thường

Email báo đăng nhập lạ vào Google/GitHub, hoặc có bản phát hành bạn không tạo → đổi mật khẩu Google ngay và báo người hỗ trợ.
