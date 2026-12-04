# Tải Video

App Android tải video **YouTube, TikTok, Facebook** về điện thoại (MP4 hoặc MP3), lưu vào thư viện ảnh và gửi Zalo. Cài file APK là dùng được ngay, không cần máy chủ.

## Cài app

Trang giới thiệu (gửi cho người khác): **https://ktmailboxnt-nmt.github.io/TaiVideo/**

Link tải thẳng bản mới nhất (không bao giờ đổi): **https://github.com/ktmailboxnt-nmt/TaiVideo/releases/latest/download/TaiVideo.apk**

1. Bấm link tải ở trên trên điện thoại.
2. Mở file `TaiVideo.apk`. Nếu Android hỏi *"Cho phép cài ứng dụng từ nguồn này?"* → bật **Cho phép** → bấm **Cài đặt**.
   - Nếu Google Play Protect cảnh báo → **Chi tiết khác → Vẫn cài đặt**.
3. Mở app **Tải Video**. Lần đầu bấm *Kiểm tra* sẽ mất 10–30 giây để chuẩn bị.

Có bản mới, app tự hiện thông báo "Có bản app mới" – bấm tải và cài đè.

## Cách dùng

- Trong YouTube / TikTok / Facebook: bấm **Chia sẻ → Tải Video**. Hoặc **Sao chép liên kết**, mở app, bấm **Dán**.
- Chọn chất lượng (mặc định 720p, có MP3) → **Tải về** → xong bấm **Gửi Zalo**.
- Video lưu ở thư mục `Movies/TaiVideo` (MP3 ở `Music/TaiVideo`), hiện trong thư viện ảnh.

Xem đầy đủ yêu cầu ở [SPEC.md](SPEC.md).

## Dành cho người lập trình

- Mã nguồn: `android/` – Kotlin + Jetpack Compose, dùng [youtubedl-android](https://github.com/JunkFood02/youtubedl-android) (yt-dlp + ffmpeg + QuickJS chạy trên máy).
- Mỗi lần đẩy mã lên, GitHub Actions (`.github/workflows/build-apk.yml`) tự dựng APK và đăng bản phát hành mới.
- Dựng trên máy: `cd android && gradle assembleRelease` (cần JDK 17, Android SDK 35).
- Khoá ký app nằm ở `android/app/taivideo.jks.enc` (đã mã hoá AES-256). GitHub giải mã bằng secret `KEYSTORE_PASSWORD`; không có mật khẩu thì không ai ký được bản cập nhật giả.
- Trang giới thiệu: thư mục `docs/` (GitHub Pages).
- Bảo mật dự án: xem [BAO_MAT.md](BAO_MAT.md).
