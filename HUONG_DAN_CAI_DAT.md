# Hướng dẫn cài máy chủ "Tải Video" (Giai đoạn 1)

Tài liệu này dành cho người **không biết code**. Cứ làm lần lượt từng bước, gõ (hoặc dán) đúng các lệnh trong khung xám.

> **Máy chủ là gì?** Là một chương trình chạy liên tục trên một máy tính. App trên điện thoại gửi link video tới máy chủ, máy chủ tải video về, đổi thành file MP4 rồi gửi lại cho điện thoại.

---

## Bước 0. Chọn nơi đặt máy chủ

Chọn **một** trong hai cách:

| | Cách A – Máy tính ở nhà/cơ quan | Cách B – Thuê VPS |
|---|---|---|
| Chi phí | Miễn phí (tốn điện) | ~100–150 nghìn đồng/tháng |
| Yêu cầu | Máy bật suốt ngày đêm, không cho ngủ | Không cần máy riêng |
| Ra Internet qua | Cloudflare Tunnel (miễn phí, cần 1 tên miền) | Địa chỉ IP của VPS |
| Hợp với | Ít người dùng, đã có máy để sẵn | Muốn ổn định, không phải lo máy ở nhà |

Máy cần tối thiểu: 2 GB RAM, 20 GB ổ trống. Windows 10/11, macOS hoặc Linux (Ubuntu) đều được.

---

## Bước 1. Cài Docker

Docker giúp cài toàn bộ máy chủ (yt-dlp, ffmpeg…) bằng 1 lệnh, không phải cài từng thứ.

- **Windows / macOS (Cách A):** tải **Docker Desktop** tại https://www.docker.com/products/docker-desktop/ → cài đặt → khởi động lại máy → mở Docker Desktop, chờ biểu tượng cá voi báo "Engine running".
  Vào *Settings → General* → bật **"Start Docker Desktop when you sign in"** để Docker tự chạy khi bật máy.
  Windows: vào *Cài đặt → Hệ thống → Nguồn điện* → chọn *Không bao giờ* cho mục ngủ (Sleep), để máy không tự ngủ.
- **VPS Ubuntu (Cách B):** đăng nhập VPS (nhà cung cấp sẽ gửi địa chỉ IP và mật khẩu; trên Windows mở *Terminal* rồi gõ `ssh root@ĐỊA-CHỈ-IP`), sau đó dán:

  ```
  curl -fsSL https://get.docker.com | sh
  ```

Kiểm tra: mở cửa sổ lệnh (Windows: *Terminal* hoặc *PowerShell*; macOS: *Terminal*) và gõ:

```
docker --version
```

Thấy hiện số phiên bản là được.

---

## Bước 2. Lấy mã nguồn về máy

**Cách dễ:** vào trang GitHub của dự án → nút xanh **Code** → **Download ZIP** → giải nén ra, ví dụ vào `C:\TaiVideo` (Windows) hoặc thư mục `TaiVideo` trong máy.

**Hoặc** dùng lệnh (VPS thường dùng cách này):

```
git clone https://github.com/ktmailboxnt-nmt/TaiVideo.git
```

Sau đó đi vào thư mục `server`:

```
cd TaiVideo/server
```

(Windows nếu giải nén vào `C:\TaiVideo`: gõ `cd C:\TaiVideo\server`.)

---

## Bước 3. Đặt mã truy cập (API key)

Mã truy cập giống mật khẩu: chỉ ai có mã mới dùng được máy chủ của bạn.

1. Trong thư mục `server`, **sao chép** file `.env.example` thành file mới tên **`.env`** (có dấu chấm ở đầu, không có đuôi .txt).
   - Lệnh trên Windows: `copy .env.example .env`
   - Lệnh trên macOS/Linux: `cp .env.example .env`
2. Mở file `.env` bằng Notepad (hoặc trên VPS: `nano .env`).
3. Sửa dòng `API_KEY=doi-ma-nay` thành một mã dài, khó đoán, ví dụ:
   `API_KEY=TaiVideo-k8Xq2mPz7Rw4Ln9Vb3Yt`
   (chỉ dùng chữ không dấu, số và dấu gạch ngang, không có khoảng trắng.)
4. Lưu lại. (Trên `nano`: bấm `Ctrl+O`, `Enter`, rồi `Ctrl+X`.)

**Ghi lại mã này** – sau này nhập vào màn hình Cài đặt của app.

---

## Bước 4. Bật máy chủ

Vẫn ở thư mục `server`, gõ:

```
docker compose up -d --build
```

Lần đầu mất khoảng 3–10 phút để tải các thành phần. Xong, máy chủ tự chạy nền và **tự bật lại** khi khởi động lại máy.

---

## Bước 5. Kiểm tra máy chủ (nghiệm thu phần 1)

Mở trình duyệt **trên chính máy đó** và vào:

```
http://localhost:8000/health
```

(Trên VPS thì mở từ máy của bạn: `http://ĐỊA-CHỈ-IP:8000/health`.)

Thấy dòng như sau là **đạt**:

```
{"status":"OK","server_version":"1.0.0","yt_dlp_version":"2026.11.23"}
```

---

## Bước 6. Tải thử 3 video (nghiệm thu phần 2)

Chưa có app điện thoại (Giai đoạn 2), nên ta thử ngay trên trình duyệt:

1. Mở `http://localhost:8000/docs` – trang thử nghiệm của máy chủ.
2. Bấm nút **Authorize** (góc phải, hình ổ khoá) → dán mã truy cập ở Bước 3 → **Authorize** → **Close**.
3. Mở mục **POST /download** → bấm **Try it out** → sửa ô nội dung thành:

   ```
   {"url": "DÁN-LINK-YOUTUBE-VÀO-ĐÂY", "quality": "720"}
   ```

   → bấm **Execute**. Kéo xuống phần *Response body*, chép lại chuỗi `"id"` (một dãy chữ số dài).
4. Mở mục **GET /status/{job_id}** → **Try it out** → dán `id` → **Execute**. Bấm Execute vài lần cho tới khi thấy `"status": "done"` và `"progress": 100`.
5. Mở mục **GET /file/{job_id}** → **Try it out** → dán `id` → **Execute** → bấm **Download file** hiện ra. Mở file MP4 xem được là **đạt**.
6. Làm lại bước 3–5 với **1 link Facebook** và **1 link TikTok**.

Muốn thử nhanh thông tin video (tiêu đề, các mức chất lượng) thì dùng mục **POST /info** với `{"url": "..."}`.

Ý nghĩa `quality`: `360`, `720`, `1080`, `best` (tốt nhất có sẵn) hoặc `mp3` (chỉ lấy tiếng).

---

## Bước 7. Đưa máy chủ ra Internet (để điện thoại dùng được ở mọi nơi)

### Cách A – Máy ở nhà/cơ quan: Cloudflare Tunnel

Cần 1 tên miền (mua ~250 nghìn/năm, ví dụ `tencuaban.com`) và tài khoản Cloudflare miễn phí.

1. Đăng ký tại https://dash.cloudflare.com, thêm tên miền vào Cloudflare (làm theo hướng dẫn trên trang, đổi "nameserver" ở nơi mua tên miền).
2. Vào **Zero Trust → Networks → Tunnels → Create a tunnel** → chọn **Cloudflared** → đặt tên `taivideo` → **Save**.
3. Trang tiếp theo hiện một lệnh dài có chứa chuỗi `eyJ...` – đó là **token**. Chép **chỉ phần chuỗi `eyJ...`**.
4. Mở file `.env`, dán vào dòng `CLOUDFLARE_TUNNEL_TOKEN=eyJ...`, lưu lại.
5. Trở lại Cloudflare, bấm **Next** → phần **Public Hostname**: Subdomain `taivideo`, Domain chọn tên miền của bạn; **Service**: Type `HTTP`, URL `taivideo:8000` → **Save**.
6. Bật lại máy chủ kèm tunnel:

   ```
   docker compose --profile tunnel up -d
   ```

7. Thử: mở `https://taivideo.tencuaban.com/health` trên điện thoại (tắt Wi-Fi, dùng 4G) – thấy `"status":"OK"` là xong.

Địa chỉ máy chủ để nhập vào app: `https://taivideo.tencuaban.com`

### Cách B – VPS

- Nếu nhà cung cấp VPS có tường lửa, mở cổng **8000**.
- Địa chỉ máy chủ để nhập vào app: `http://ĐỊA-CHỈ-IP:8000`
- Khuyên dùng thêm Cloudflare Tunnel như Cách A (nếu có tên miền) để có `https://` – an toàn hơn vì mã truy cập được mã hoá khi gửi đi.

---

## Dùng hằng ngày

Mọi lệnh dưới đây gõ trong thư mục `server`.

| Muốn… | Lệnh |
|---|---|
| Xem máy chủ có đang chạy không | `docker compose ps` |
| Dừng máy chủ | `docker compose down` |
| Bật lại | `docker compose up -d` (thêm `--profile tunnel` nếu dùng Cách A) |
| Khởi động lại | `docker compose restart` |
| Xem nhật ký đang chạy | `docker compose logs -f --tail 100` (bấm `Ctrl+C` để thoát) |
| Cập nhật mã nguồn mới | tải mã mới (hoặc `git pull`), rồi `docker compose up -d --build` |

**Tự động:**

- **3 giờ sáng mỗi ngày**, máy chủ tự khởi động lại và **cập nhật yt-dlp** bản mới nhất (nếu lúc đó đang có người tải thì chờ tải xong).
- File video tạm trên máy chủ **tự xoá** sau 1 giờ, hoặc ngay khi app tải về xong.
- Tối đa **3 video** được xử lý cùng lúc, video thứ 4 trở đi xếp hàng chờ. Video dài quá **3 giờ** bị từ chối.

**Xem link nào bị lỗi:** mở file `server/data/logs/loi.log` bằng Notepad. Mỗi dòng ghi thời gian, loại lỗi, link:

| Loại lỗi | Nghĩa |
|---|---|
| `private` | Video riêng tư / cần đăng nhập |
| `invalid_url` | Link sai hoặc không phải video |
| `unavailable` | Trang đó đang chặn hoặc yt-dlp chưa theo kịp – thường tự hết sau vài ngày khi yt-dlp cập nhật |
| `server_error` | Lỗi máy chủ – gửi file này cho người hỗ trợ |

---

## Gặp sự cố

| Hiện tượng | Cách xử lý |
|---|---|
| `docker: command not found` / `'docker' is not recognized` | Docker chưa cài hoặc Docker Desktop chưa mở. Mở Docker Desktop, chờ "Engine running". |
| `/health` không mở được | Gõ `docker compose ps` xem có dòng `taivideo` đang `Up` không. Nếu không: `docker compose logs --tail 50` để xem lý do. |
| Nhật ký báo **"Chưa đặt API_KEY"** | Chưa làm Bước 3, hoặc file tên `.env.txt` thay vì `.env`. Sửa xong gõ `docker compose up -d`. |
| Báo `port is already allocated` | Cổng 8000 đang bị chương trình khác dùng. Sửa trong `docker-compose.yml` dòng `"8000:8000"` thành `"8080:8000"`, rồi dùng cổng 8080. |
| Gọi API báo `Sai mã truy cập` | Mã nhập không khớp dòng `API_KEY` trong `.env`. |
| YouTube báo lỗi `unavailable` liên tục | Chạy `docker compose restart` để cập nhật yt-dlp ngay. Nếu vẫn lỗi: YouTube có thể đang chặn địa chỉ IP của VPS (hay gặp với VPS nước ngoài) – thử VPS khác hoặc dùng Cách A. |
| Video dài tải rất lâu ở 90–99% | Máy chủ đang đổi video sang định dạng H.264 cho điện thoại phát được; máy yếu thì cần thời gian. Bình thường. |

---

## Dành cho người lập trình

- Mã máy chủ: `server/app/` (FastAPI). `downloader.py` là phần tải/đổi định dạng, `main.py` là các API.
- Chạy thử không cần Docker (cần Python 3.11+, ffmpeg, deno):
  ```
  cd server
  pip install -r requirements-dev.txt
  API_KEY=abc DATA_DIR=./data uvicorn app.main:app --reload
  ```
- Kiểm thử tự động (dùng video tạo sẵn, không cần Internet): `cd server && pytest -q`
- Mọi API (trừ `/health`) cần header `X-API-Key`. Lỗi trả về dạng `{"error": "<mã>", "message": "<câu tiếng Việt>"}`.
- Ngoài 5 API trong SPEC, có thêm `GET /check` (app kiểm tra mã truy cập) và `DELETE /file/{id}` (app báo đã tải xong hoặc bấm Huỷ → máy chủ xoá file / dừng tải).
