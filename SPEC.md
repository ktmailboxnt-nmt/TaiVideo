# Yêu cầu – App Tải Video (bản trao đổi lại, 04/12/2026)

## Mục đích
Lưu video **YouTube, TikTok, Facebook** về điện thoại để **gửi qua Zalo**.

## Phạm vi
- Chỉ **Android** (từ Android 8.0).
- **Cài file APK là dùng ngay**, không cần máy chủ: bộ tải (yt-dlp + ffmpeg) nằm trong app.
- APK do GitHub tự dựng, tải ở trang Releases của dự án.

## Chức năng
- Dán link (nút "Dán", tự điền nếu bộ nhớ tạm có link) hoặc bấm **Chia sẻ → Tải Video** từ app khác.
- "Kiểm tra" → ảnh bìa, tiêu đề, thời lượng, nguồn.
- Chất lượng: 360p / **720p (mặc định)** / 1080p (chỉ hiện mức có sẵn) và **MP3**.
- Tải nền có thông báo, tắt màn hình vẫn tải; tối đa 2 video cùng lúc; nút Huỷ, Thử lại.
- Lưu MP4 (ưu tiên H.264 + AAC) vào `Movies/TaiVideo`, MP3 vào `Music/TaiVideo` – hiện trong thư viện ảnh.
- Tải xong: nút **Gửi Zalo**, Xem, Chia sẻ khác.
- Màn **Đã tải**: danh sách, tìm theo tên, Gửi Zalo / Xem / Xoá.
- **Cắt** (nút ✂️ ở mỗi video/MP3 đã tải; nút "Cắt video / nhạc có sẵn trong máy" ở tab Đã tải; hoặc Chia sẻ 1 video/bài nhạc từ app khác → "Cắt bằng Tải Video"): kéo chọn đoạn (mặc định 30 giây đầu), chỉnh ±1 giây, nghe thử.
  - Video → lưu **đoạn video MP4**, hoặc **chỉ lấy nhạc MP3**.
  - MP3 dùng làm: **nhạc chuông cuộc gọi / âm báo / chuông báo thức** (tự đặt mặc định, cần quyền "Sửa đổi cài đặt hệ thống" 1 lần) hoặc chỉ lưu MP3. Tuỳ chọn to dần đầu / nhỏ dần cuối.
- Màn **Cài đặt**: chất lượng mặc định, cập nhật bộ tải, phiên bản app.
- Bộ tải tự cập nhật mỗi ngày; giao diện tiếng Việt, chữ to, chế độ tối; lỗi báo dễ hiểu.

## Giới hạn
- Không tải được video riêng tư / cần đăng nhập / livestream đang phát; video dài tối đa 3 giờ.
- Lưu ý bản quyền hiện 1 lần khi mở app lần đầu.

## Phát hành và chia sẻ
- Trang giới thiệu `ktmailboxnt-nmt.github.io/TaiVideo` (nút tải, hướng dẫn cài, mã QR).
- Link tải cố định: `.../releases/latest/download/TaiVideo.apk` (luôn là bản mới nhất).
- App tự kiểm tra bản mới trên GitHub và hiện thông báo "Có bản app mới".
- Khoá ký app được mã hoá; chỉ GitHub (có mật khẩu bí mật) ký được bản phát hành.
