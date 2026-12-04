# Bảo mật dự án Tải Video – các bước chủ dự án tự làm

Làm trên máy tính (dễ hơn điện thoại), đăng nhập GitHub bằng tài khoản **ktmailboxnt-nmt**.
Mọi đường dẫn dưới đây bắt đầu từ trang dự án: https://github.com/ktmailboxnt-nmt/TaiVideo

> **Ai sửa được mã của bạn?** Hiện tại **chỉ bạn**. Người khác chỉ xem và sao chép được (vì dự án công khai);
> họ có thể *đề nghị* sửa (pull request) nhưng không có tác dụng gì nếu bạn không bấm đồng ý.
> Các bước dưới đây khoá chặt thêm.

## 1. Thêm mật khẩu khoá ký app (BẮT BUỘC – thiếu bước này GitHub không dựng APK được)

1. Vào **Settings** (tab trên cùng, hình bánh răng) → cột trái **Secrets and variables** → **Actions**.
2. Bấm nút xanh **New repository secret**.
3. **Name:** `KEYSTORE_PASSWORD`
4. **Secret:** dán mật khẩu Claude đưa trong cuộc trò chuyện (28 ký tự).
5. Bấm **Add secret**.

**Cất mật khẩu này ở chỗ an toàn** (ví dụ ghi chú riêng tư, sổ tay). Nếu mất, sẽ không ra được bản cập nhật
cho những người đã cài app – họ phải gỡ app rồi cài lại. Không gửi mật khẩu này cho ai.

## 2. Bật trang giới thiệu app (ktmailboxnt-nmt.github.io/TaiVideo)

1. **Settings** → cột trái **Pages**.
2. Mục **Source** chọn **Deploy from a branch**.
3. Mục **Branch** chọn `ccr-2c22c0ec-ir6rmg`, thư mục chọn `/docs` → **Save**.
4. Chờ 1–2 phút, mở https://ktmailboxnt-nmt.github.io/TaiVideo/ để xem.

## 3. Bật bảo mật tài khoản: xác thực 2 lớp (quan trọng nhất)

Kẻ xấu muốn sửa mã thì phải chiếm được tài khoản GitHub của bạn. Xác thực 2 lớp chặn việc đó.

1. Bấm ảnh đại diện góc phải → **Settings** → cột trái **Password and authentication**.
2. Mục **Two-factor authentication** → **Enable** → làm theo hướng dẫn (dùng app Google Authenticator hoặc tin nhắn).
3. **Lưu các mã khôi phục (recovery codes)** ở chỗ an toàn.

## 4. Chặn xoá / ghi đè lịch sử mã

1. Trang dự án → **Settings** → cột trái **Rules** → **Rulesets** → **New ruleset** → **New branch ruleset**.
2. **Ruleset name:** `bao-ve`. **Enforcement status:** `Active`.
3. Mục **Target branches** → **Add target** → **Include default branch**.
4. Mục **Rules**: để tích sẵn **Restrict deletions** và **Block force pushes**.
5. Bấm **Create**.

## 5. Không cho sửa bản APK đã phát hành

1. **Settings** → **General** → kéo xuống mục **Releases**.
2. Tích **Enable release immutability** (nếu có) → Save.

Bản APK đã đăng sẽ không thể bị thay thế lén bằng file khác.

## 6. Kiểm tra không có ai khác có quyền

1. **Settings** → cột trái **Collaborators** (có thể phải nhập lại mật khẩu).
2. Danh sách phải **trống** (chỉ có bạn). Nếu có tên lạ → **Remove**.

## 7. Giới hạn quyền của GitHub Actions

1. **Settings** → **Actions** → **General**.
2. Mục **Fork pull request workflows from outside collaborators** chọn **Require approval for all outside collaborators**.
3. Mục **Workflow permissions** chọn **Read repository contents and packages permissions** → **Save**.
   (Quy trình dựng APK tự xin quyền đăng bản phát hành khi cần, không bị ảnh hưởng.)

## 8. Nhận cảnh báo lỗ hổng

**Settings** → **Advanced Security** (hoặc **Code security**) → bật **Dependabot alerts**.

---

### Nếu thấy điều bất thường

- Email từ GitHub báo đăng nhập lạ → đổi mật khẩu GitHub ngay, kiểm tra bước 3 và 6.
- Có bản phát hành bạn không tạo → báo Claude để kiểm tra.
