# Spec – App Tải Video MXH

> Bản sao từ tài liệu gốc: https://claude.ai/artifact/X7pUvHY8M1Lnj7hVzL2wkB (ngày 2026-12-04)

## 1. Tổng quan

App "Tải Video" cho phép dán link (hoặc bấm Chia sẻ) từ YouTube, Facebook, TikTok, Instagram… rồi tải video về điện thoại thành **file MP4 thật** (hoặc MP3 chỉ có tiếng), lưu vào thư viện ảnh để xem, gửi, chỉnh sửa ngoài app.

- **Người dùng:** cá nhân và đồng nghiệp trong đơn vị, không rành công nghệ → giao diện tiếng Việt, càng ít bước càng tốt.
- **Nền tảng:** Flutter, một mã nguồn cho cả hai. Làm **Android trước** (cài bằng APK), iOS làm sau.
- **Cách dùng spec này với Claude Code:** tạo thư mục dự án mới, lưu tài liệu này thành file `SPEC.md`, rồi nhắn: *"Đọc SPEC.md và làm Giai đoạn 1. Giải thích cho tôi bằng tiếng Việt, đơn giản vì tôi không biết code."* Làm xong giai đoạn nào thì thử rồi mới sang giai đoạn tiếp.

## 2. Kiến trúc

Hệ thống gồm 2 phần: **app trên điện thoại** (chỉ lo giao diện, tải file về, lưu vào máy) và **máy chủ nhỏ** chạy công cụ mã nguồn mở **yt-dlp** + **ffmpeg** (lo việc lấy video từ mạng xã hội). Lý do: khi Facebook/TikTok đổi cách bảo vệ, chỉ cần cập nhật yt-dlp trên máy chủ, không phải sửa và cài lại app trên mọi điện thoại.

Luồng hoạt động:

1. Người dùng dán link hoặc bấm Chia sẻ → chọn app "Tải Video".
2. App gửi link lên máy chủ → máy chủ trả về tiêu đề, ảnh bìa, thời lượng, các mức chất lượng.
3. Người dùng chọn chất lượng → máy chủ tải video, ghép hình + tiếng thành MP4 bằng ffmpeg.
4. App tải file MP4 từ máy chủ về, hiện thanh tiến trình.
5. App lưu vào thư viện ảnh/album "Tải Video"; máy chủ xoá file tạm.

**Nơi đặt máy chủ** (chọn 1, quyết định trước Giai đoạn 1):

- Máy tính để bàn ở nhà/cơ quan, bật liên tục, mở ra Internet qua Cloudflare Tunnel (miễn phí).
- Thuê VPS nhỏ (khoảng 100–150 nghìn đồng/tháng).

## 3. Chức năng app điện thoại

App có 3 màn hình, điều hướng bằng thanh tab dưới cùng: **Tải**, **Đã tải**, **Cài đặt**.

**3.1 Màn hình Tải (màn hình chính)**

- Ô dán link to, nút "Dán" tự lấy link từ bộ nhớ tạm; khi mở app mà bộ nhớ tạm đang có link mạng xã hội thì tự điền sẵn.
- Nhận link qua nút **Chia sẻ** của Android/iOS từ YouTube, Facebook, TikTok… (app hiện trong danh sách chia sẻ).
- Bấm "Kiểm tra" → hiện ảnh bìa, tiêu đề, thời lượng, nguồn (YouTube/Facebook…).
- Chọn chất lượng: 360p, 720p, 1080p (chỉ hiện mức có sẵn) và "Chỉ âm thanh (MP3)". Mặc định theo Cài đặt.
- Bấm "Tải về" → thanh tiến trình %, nút Huỷ. Xong thì báo "Đã lưu vào thư viện ảnh" kèm nút Mở / Chia sẻ.
- Tải được nhiều video cùng lúc (hàng đợi, tối đa 3 video song song); vẫn tải khi tắt màn hình, có thông báo tiến trình.

**3.2 Màn hình Đã tải**

- Danh sách video đã tải: ảnh bìa, tiêu đề, ngày tải, dung lượng, nguồn.
- Bấm vào để xem bằng trình phát trong app; nút Chia sẻ (Zalo, Messenger…), Xoá.
- Ô tìm kiếm theo tiêu đề.

**3.3 Màn hình Cài đặt**

- Địa chỉ máy chủ và mã truy cập (API key) — nhập 1 lần.
- Chất lượng mặc định.
- Nút "Kiểm tra kết nối máy chủ".
- Phiên bản app.

## 4. Máy chủ

Máy chủ viết bằng Python (FastAPI), đóng gói Docker để cài bằng 1 lệnh. Mọi yêu cầu phải kèm mã truy cập (header `X-API-Key`), để người lạ không dùng ké.

| API | Gửi lên | Trả về |
|---|---|---|
| `POST /info` | link video | tiêu đề, ảnh bìa, thời lượng, nguồn, danh sách mức chất lượng |
| `POST /download` | link + mức chất lượng (hoặc `mp3`) | mã công việc (job id) |
| `GET /status/{id}` | — | trạng thái (đang chờ / đang tải / xong / lỗi), % tiến trình, mã lỗi |
| `GET /file/{id}` | — | file MP4/MP3 (hỗ trợ tải tiếp khi rớt mạng) |
| `GET /health` | — | máy chủ còn sống, phiên bản yt-dlp |

Yêu cầu khác:

- Dùng yt-dlp để lấy video, ffmpeg để ghép hình + tiếng thành MP4 (H.264 + AAC để mọi điện thoại phát được) hoặc đổi sang MP3.
- Tối đa 3 công việc chạy cùng lúc, còn lại xếp hàng; giới hạn video dài 3 giờ.
- Tự xoá file tạm sau 1 giờ hoặc ngay khi app tải xong.
- Tự cập nhật yt-dlp mỗi ngày (lúc 3 giờ sáng) để không bị hỏng khi nền tảng thay đổi.
- Ghi log lỗi đơn giản để biết link nào hỏng.
- Kèm file hướng dẫn cài đặt từng bước bằng tiếng Việt cho người không biết code.

## 5. Yêu cầu kỹ thuật

- **Hệ điều hành:** Android 8.0 trở lên; iOS 14 trở lên (giai đoạn sau).
- **Thư viện Flutter gợi ý:** `dio` (tải file, tiến trình, tải tiếp), `gal` (lưu vào thư viện ảnh), `receive_sharing_intent` (nhận link từ nút Chia sẻ), `share_plus` (chia sẻ file), `video_player`, `sqflite` (lịch sử), `flutter_local_notifications`.
- **Quyền:** chỉ xin khi cần và giải thích bằng tiếng Việt — lưu ảnh/video, thông báo, Internet.
- **Lưu file:** Android lưu vào `Movies/TaiVideo` (MP3 vào `Music/TaiVideo`); iOS lưu vào album "Tải Video" trong Ảnh.
- **Giao diện:** toàn bộ tiếng Việt, chữ lớn, nút to, hỗ trợ chế độ tối.
- **Thông báo lỗi dễ hiểu**, không hiện mã lỗi kỹ thuật:
  - "Link không hợp lệ hoặc không phải video"
  - "Video riêng tư hoặc cần đăng nhập, không tải được"
  - "Không kết nối được máy chủ, kiểm tra mạng hoặc Cài đặt"
  - "Trang này tạm thời không tải được, thử lại sau"
  - "Bộ nhớ điện thoại đã đầy"
- **Phiên bản:** ghi số phiên bản trên màn hình Cài đặt và trong tên file APK.

## 6. Giai đoạn làm và nghiệm thu

Làm từng giai đoạn, thử đạt hết tiêu chí mới sang giai đoạn sau.

| Giai đoạn | Nội dung | Nghiệm thu khi |
|---|---|---|
| 1. Máy chủ | API mục 4, Docker, hướng dẫn cài | Mở trình duyệt gọi `/health` thấy OK; tải thử 1 link YouTube, 1 Facebook, 1 TikTok ra MP4 xem được |
| 2. App Android cơ bản | Màn hình Tải (dán link, chọn chất lượng, tiến trình), Cài đặt, xuất APK | Cài APK, dán 3 link trên → video nằm trong thư viện ảnh, mở bằng app Ảnh và gửi qua Zalo được |
| 3. Tiện ích | Nút Chia sẻ, hàng đợi, tải nền + thông báo, MP3, màn hình Đã tải | Từ app TikTok bấm Chia sẻ → Tải Video → tải xong; tắt màn hình vẫn tải tiếp |
| 4. iOS | Chạy trên iPhone, lưu vào Ảnh | Cài thử qua Xcode/TestFlight, tải và lưu được như Android |

Giai đoạn 4 cần máy Mac và tài khoản Apple Developer (99 USD/năm).

## 7. Giới hạn và lưu ý

- **Không tải được:** video riêng tư, video trong nhóm kín, story/nội dung cần đăng nhập, livestream đang phát. Phiên bản này không lưu tài khoản mạng xã hội của ai.
- **Thỉnh thoảng hỏng:** khi nền tảng thay đổi, một trang có thể lỗi vài ngày cho tới khi yt-dlp ra bản sửa (máy chủ tự cập nhật hằng ngày).
- **Không đưa lên Google Play/App Store:** hai chợ này thường từ chối app tải video từ YouTube… Android phát hành nội bộ bằng APK; iOS dùng TestFlight cho nhóm nhỏ.
- **Bản quyền:** dùng cho video của mình/đơn vị hoặc video được phép sử dụng; ghi nguồn khi dùng lại. App hiện 1 dòng nhắc này ở lần mở đầu tiên.
- **Câu hỏi còn mở:** đặt máy chủ ở đâu (máy nhà hay VPS); bao nhiêu người dùng chung.
