#!/bin/sh
# Mỗi lần máy chủ khởi động: cập nhật yt-dlp lên bản mới nhất rồi mới chạy.
# (Máy chủ tự khởi động lại lúc 3 giờ sáng mỗi ngày, nên ngày nào cũng được cập nhật.)
if [ "${AUTO_UPDATE:-1}" = "1" ]; then
  echo "Đang cập nhật yt-dlp..."
  pip install --no-cache-dir --quiet --upgrade "yt-dlp[default]" \
    || echo "Không cập nhật được yt-dlp (mất mạng?), dùng bản cũ."
fi
exec uvicorn app.main:app --host 0.0.0.0 --port 8000 --proxy-headers --forwarded-allow-ips='*'
