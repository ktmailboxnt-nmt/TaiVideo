"""Kiểm thử máy chủ bằng video giả tạo tại chỗ (không cần Internet).

Chạy: cd server && pytest -q
"""

import functools
import http.server
import json
import os
import subprocess
import tempfile
import threading
import time
from pathlib import Path

import pytest

TMP = Path(tempfile.mkdtemp(prefix="taivideo-test-"))
os.environ["DATA_DIR"] = str(TMP / "data")
os.environ["API_KEY"] = "ma-thu-nghiem"
os.environ["AUTO_UPDATE"] = "0"

from fastapi.testclient import TestClient  # noqa: E402

from app.main import app  # noqa: E402

KEY = {"X-API-Key": "ma-thu-nghiem"}


@pytest.fixture(scope="session")
def media_server():
    media = TMP / "media"
    media.mkdir()
    base = ["ffmpeg", "-y", "-loglevel", "error",
            "-f", "lavfi", "-i", "testsrc2=size=1280x720:rate=25:duration=3",
            "-f", "lavfi", "-i", "sine=frequency=440:duration=3"]
    # VP9 + Opus: điện thoại cũ không phát được -> máy chủ phải đổi sang H.264 + AAC.
    subprocess.run(base + ["-c:v", "libvpx-vp9", "-deadline", "realtime", "-cpu-used", "8",
                           "-c:a", "libopus", str(media / "vp9.webm")], check=True)
    # H.264 + AAC sẵn: chỉ cần đóng gói lại.
    subprocess.run(base + ["-c:v", "libx264", "-preset", "ultrafast", "-pix_fmt", "yuv420p",
                           "-c:a", "aac", str(media / "h264.mp4")], check=True)
    handler = functools.partial(http.server.SimpleHTTPRequestHandler, directory=str(media))
    handler.log_message = lambda *a, **k: None
    srv = http.server.ThreadingHTTPServer(("127.0.0.1", 0), handler)
    srv.handle_error = lambda *a: None  # bỏ qua lỗi "ngắt kết nối" vô hại
    threading.Thread(target=srv.serve_forever, daemon=True).start()
    yield f"http://127.0.0.1:{srv.server_address[1]}"
    srv.shutdown()


@pytest.fixture(scope="session")
def client():
    with TestClient(app) as c:
        yield c


def probe(path: Path) -> dict:
    out = subprocess.run(["ffprobe", "-v", "error", "-show_streams", "-of", "json", str(path)],
                         capture_output=True, text=True, check=True).stdout
    return {s["codec_type"]: s["codec_name"] for s in json.loads(out)["streams"]}


def wait_done(client, job_id, timeout=60):
    end = time.time() + timeout
    while time.time() < end:
        st = client.get(f"/status/{job_id}", headers=KEY).json()
        if st["status"] not in ("queued", "downloading"):
            return st
        time.sleep(0.3)
    raise AssertionError("quá thời gian chờ")


def test_health_khong_can_ma(client):
    r = client.get("/health")
    assert r.status_code == 200
    assert r.json()["status"] == "OK"
    assert r.json()["yt_dlp_version"]


def test_sai_ma_bi_tu_choi(client):
    r = client.post("/info", json={"url": "https://example.com"})
    assert r.status_code == 401
    r = client.post("/info", json={"url": "https://example.com"}, headers={"X-API-Key": "sai"})
    assert r.status_code == 401
    assert r.json()["error"] == "unauthorized"
    assert client.get("/check", headers=KEY).status_code == 200


def test_link_khong_hop_le(client):
    r = client.post("/info", json={"url": "không phải link"}, headers=KEY)
    assert r.status_code == 400
    assert r.json()["message"] == "Link không hợp lệ hoặc không phải video"


def test_info(client, media_server):
    r = client.post("/info", json={"url": f"Xem nè {media_server}/vp9.webm hay lắm"}, headers=KEY)
    assert r.status_code == 200, r.text
    data = r.json()
    assert data["url"] == f"{media_server}/vp9.webm"
    assert data["title"] == "vp9"
    # Link file trần không có thông tin độ phân giải -> chỉ "tốt nhất" + MP3.
    assert data["qualities"] == ["best", "mp3"]


def test_tinh_muc_chat_luong():
    from app.downloader import _available_qualities as q
    fmt = lambda w, h, v="avc1": {"width": w, "height": h, "vcodec": v}  # noqa: E731
    assert q({"formats": [fmt(640, 360), fmt(1280, 720)]}) == ["360", "720"]
    assert q({"formats": [fmt(1920, 1080), fmt(None, None, "none")]}) == ["360", "720", "1080"]
    # Video dọc TikTok 1080x1920 vẫn là 1080p.
    assert q({"formats": [fmt(1080, 1920)]}) == ["360", "720", "1080"]
    assert q({"formats": [fmt(576, 1024)]}) == ["360"]
    assert q({"formats": [fmt(256, 144)]}) == ["360"]
    assert q({"formats": [{"vcodec": "none"}]}) == []


@pytest.mark.parametrize("name", ["vp9.webm", "h264.mp4"])
def test_tai_mp4_h264_aac(client, media_server, name):
    r = client.post("/download", json={"url": f"{media_server}/{name}", "quality": "720"},
                    headers=KEY)
    assert r.status_code == 200, r.text
    job_id = r.json()["id"]
    st = wait_done(client, job_id)
    assert st["status"] == "done", st
    assert st["progress"] == 100
    assert st["filename"].endswith(".mp4")

    r = client.get(f"/file/{job_id}", headers=KEY)
    assert r.status_code == 200
    assert r.headers["content-type"] == "video/mp4"
    out = TMP / f"out-{name}.mp4"
    out.write_bytes(r.content)
    assert probe(out) == {"video": "h264", "audio": "aac"}

    # Tải tiếp khi rớt mạng (Range).
    r2 = client.get(f"/file/{job_id}", headers={**KEY, "Range": "bytes=100-199"})
    assert r2.status_code == 206
    assert r2.content == r.content[100:200]

    # App báo đã lấy xong -> máy chủ xoá file tạm.
    assert client.delete(f"/file/{job_id}", headers=KEY).status_code == 200
    assert client.get(f"/status/{job_id}", headers=KEY).status_code == 404
    assert not (Path(os.environ["DATA_DIR"]) / "jobs" / job_id).exists()


def test_tai_mp3(client, media_server):
    r = client.post("/download", json={"url": f"{media_server}/h264.mp4", "quality": "mp3"},
                    headers=KEY)
    st = wait_done(client, r.json()["id"])
    assert st["status"] == "done", st
    assert st["filename"].endswith(".mp3")
    r = client.get(f"/file/{st['id']}", headers=KEY)
    assert r.headers["content-type"] == "audio/mpeg"
    out = TMP / "out.mp3"
    out.write_bytes(r.content)
    assert probe(out) == {"audio": "mp3"}


def test_chat_luong_sai(client, media_server):
    r = client.post("/download", json={"url": f"{media_server}/h264.mp4", "quality": "4k"},
                    headers=KEY)
    assert r.status_code == 400


def test_link_hong_bao_loi(client, media_server):
    r = client.post("/download", json={"url": f"{media_server}/khong-co.mp4", "quality": "720"},
                    headers=KEY)
    st = wait_done(client, r.json()["id"])
    assert st["status"] == "error"
    assert st["message"]
    log_file = Path(os.environ["DATA_DIR"]) / "logs" / "loi.log"
    assert "khong-co.mp4" in log_file.read_text(encoding="utf-8")


def test_file_chua_xong(client):
    assert client.get("/file/khongton", headers=KEY).status_code == 404


def test_gioi_han_3_gio_va_livestream():
    from app.downloader import AppError, _check_limits
    _check_limits({"duration": 3 * 3600})
    with pytest.raises(AppError) as e:
        _check_limits({"duration": 3 * 3600 + 1})
    assert e.value.code == "too_long"
    with pytest.raises(AppError) as e:
        _check_limits({"is_live": True})
    assert e.value.code == "live"


def test_phan_loai_loi():
    from app.downloader import classify_error as c
    assert c(Exception("ERROR: [youtube] abc: Private video. Sign in if you've been granted access")) == "private"
    assert c(Exception("ERROR: Unsupported URL: https://example.com")) == "invalid_url"
    assert c(Exception("ERROR: [TikTok] 123: Unable to extract webpage video data")) == "unavailable"
