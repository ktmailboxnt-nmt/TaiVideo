FROM python:3.12-slim

# ffmpeg: ghép hình + tiếng, đổi sang MP4/MP3. tzdata: giờ Việt Nam.
RUN apt-get update \
 && apt-get install -y --no-install-recommends ffmpeg tzdata ca-certificates \
 && rm -rf /var/lib/apt/lists/*

# Deno: yt-dlp cần một bộ chạy JavaScript để tải được YouTube.
COPY --from=denoland/deno:bin /deno /usr/local/bin/deno

WORKDIR /srv
COPY requirements.txt .
RUN pip install --no-cache-dir -r requirements.txt

COPY app ./app
COPY start.sh .

ENV TZ=Asia/Ho_Chi_Minh \
    DATA_DIR=/data \
    AUTO_UPDATE=1 \
    PYTHONUNBUFFERED=1

VOLUME /data
EXPOSE 8000
HEALTHCHECK --interval=1m --timeout=10s CMD python -c "import urllib.request; urllib.request.urlopen('http://localhost:8000/health')"
CMD ["./start.sh"]
