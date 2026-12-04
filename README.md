# Tải Video

App Android tải video **YouTube, TikTok, Facebook** về điện thoại (MP4 hoặc MP3), lưu vào thư viện ảnh và gửi Zalo. Cài file APK là dùng được ngay, không cần máy chủ.

## Cài app

1. Trên điện thoại, mở trang: **https://github.com/ktmailboxnt-nmt/TaiVideo/releases/latest**
2. Kéo xuống mục **Assets**, bấm vào file **`TaiVideo-1.0.x.apk`** (không phải file `may-cu-32bit`, trừ khi máy rất cũ).
3. Tải xong, bấm vào file để mở. Nếu Android hỏi *"Cho phép cài ứng dụng từ nguồn này?"* → bật **Cho phép** → quay lại bấm **Cài đặt**.
   - Nếu Google Play Protect cảnh báo "ứng dụng không xác định" → bấm **Chi tiết khác → Vẫn cài đặt**. (Do app không lấy từ CH Play, không phải virus.)
4. Mở app **Tải Video**. Lần đầu bấm *Kiểm tra* sẽ mất 10–30 giây để chuẩn bị.

Có bản mới: làm lại các bước trên, cài đè lên bản cũ.

## Cách dùng

- Trong YouTube / TikTok / Facebook: bấm **Chia sẻ → Tải Video**. Hoặc **Sao chép liên kết**, mở app, bấm **Dán**.
- Chọn chất lượng (mặc định 720p, có MP3) → **Tải về** → xong bấm **Gửi Zalo**.
- Video lưu ở thư mục `Movies/TaiVideo` (MP3 ở `Music/TaiVideo`), hiện trong thư viện ảnh.

Xem đầy đủ yêu cầu ở [SPEC.md](SPEC.md).

## Dành cho người lập trình

- Mã nguồn: `android/` – Kotlin + Jetpack Compose, dùng [youtubedl-android](https://github.com/JunkFood02/youtubedl-android) (yt-dlp + ffmpeg + QuickJS chạy trên máy).
- Mỗi lần đẩy mã lên, GitHub Actions (`.github/workflows/build-apk.yml`) tự dựng APK và đăng bản phát hành mới.
- Dựng trên máy: `cd android && gradle assembleRelease` (cần JDK 17, Android SDK 35).
- Khoá ký `android/app/taivideo.jks` được để công khai trong kho cho đơn giản (để bản mới cài đè được bản cũ).
