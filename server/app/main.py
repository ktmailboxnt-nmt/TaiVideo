"""Máy chủ "Tải Video" – các API ở mục 4 của SPEC.md.

Chạy thử (không cần Docker):
    API_KEY=abc DATA_DIR=./data uvicorn app.main:app --reload
rồi mở http://localhost:8000/docs
"""

from __future__ import annotations

import logging
import os
import secrets
import sys
import threading
import time
from contextlib import asynccontextmanager
from datetime import datetime, timedelta
from logging.handlers import RotatingFileHandler

import yt_dlp.version
from fastapi import Depends, FastAPI, Request
from fastapi.responses import FileResponse, JSONResponse
from fastapi.security import APIKeyHeader
from pydantic import BaseModel, Field

from . import downloader
from .downloader import AppError, manager

SERVER_VERSION = "1.0.0"

API_KEY = os.getenv("API_KEY", "")
AUTO_UPDATE = os.getenv("AUTO_UPDATE", "0") == "1"
UPDATE_HOUR = int(os.getenv("UPDATE_HOUR", "3"))

log = logging.getLogger("taivideo")

# Mã HTTP cho từng loại lỗi.
STATUS_CODES = {
    "invalid_url": 400,
    "invalid_quality": 400,
    "private": 403,
    "too_long": 400,
    "live": 400,
    "not_found": 404,
    "not_ready": 409,
    "unauthorized": 401,
    "unavailable": 502,
    "server_busy": 503,
    "server_error": 500,
}


def _setup_logging() -> None:
    log_dir = downloader.DATA_DIR / "logs"
    log_dir.mkdir(parents=True, exist_ok=True)
    fmt = logging.Formatter("%(asctime)s %(levelname)s %(message)s", "%Y-%m-%d %H:%M:%S")

    console = logging.StreamHandler(sys.stdout)
    console.setFormatter(fmt)
    root = logging.getLogger("taivideo")
    root.setLevel(logging.INFO)
    root.handlers = [console]

    # File riêng chỉ ghi lỗi: data/logs/loi.log (giữ tối đa ~5 MB x 3 file).
    errors = RotatingFileHandler(log_dir / "loi.log", maxBytes=5_000_000,
                                 backupCount=2, encoding="utf-8")
    errors.setFormatter(fmt)
    errors.setLevel(logging.WARNING)
    root.addHandler(errors)


def _auto_update_loop() -> None:
    """Mỗi ngày lúc UPDATE_HOUR giờ: chờ máy chủ rảnh rồi tự khởi động lại.
    Khi khởi động lại, Docker chạy file start.sh, file này cập nhật yt-dlp
    lên bản mới nhất trước khi mở máy chủ."""
    while True:
        now = datetime.now()
        target = now.replace(hour=UPDATE_HOUR, minute=0, second=0, microsecond=0)
        if target <= now:
            target += timedelta(days=1)
        time.sleep((target - now).total_seconds())

        log.info("Đến giờ cập nhật yt-dlp, chờ máy chủ rảnh...")
        deadline = time.time() + 2 * 3600
        while manager.busy() and time.time() < deadline:
            time.sleep(30)
        if manager.busy():
            log.warning("Máy chủ bận suốt 2 giờ, hoãn cập nhật sang ngày mai")
            continue
        manager.accepting = False
        log.info("Khởi động lại để cập nhật yt-dlp")
        logging.shutdown()
        os._exit(0)  # Docker (restart: unless-stopped) sẽ tự bật lại.


@asynccontextmanager
async def lifespan(app: FastAPI):
    _setup_logging()
    if not API_KEY or API_KEY == "doi-ma-nay":
        log.error("Chưa đặt API_KEY trong file .env – hãy làm theo HUONG_DAN_CAI_DAT.md")
        raise SystemExit(1)
    manager.start()
    if AUTO_UPDATE:
        threading.Thread(target=_auto_update_loop, daemon=True, name="cap-nhat").start()
    log.info("Máy chủ Tải Video %s đã chạy, yt-dlp %s", SERVER_VERSION,
             yt_dlp.version.__version__)
    yield


app = FastAPI(
    title="Tải Video – máy chủ",
    version=SERVER_VERSION,
    description="Bấm nút **Authorize** ở bên phải, dán mã truy cập (API_KEY) để thử các API.",
    lifespan=lifespan,
)

_key_header = APIKeyHeader(name="X-API-Key", auto_error=False,
                           description="Mã truy cập (API_KEY trong file .env)")


def require_key(key: str | None = Depends(_key_header)) -> None:
    if not key or not secrets.compare_digest(key.encode(), API_KEY.encode()):
        raise AppError("unauthorized")


downloader.ERROR_MESSAGES["unauthorized"] = "Sai mã truy cập, kiểm tra lại Cài đặt"


@app.exception_handler(AppError)
async def _app_error(request: Request, exc: AppError):
    return JSONResponse(
        status_code=STATUS_CODES.get(exc.code, 500),
        content={"error": exc.code, "message": downloader.ERROR_MESSAGES.get(exc.code, exc.message)},
    )


@app.exception_handler(Exception)
async def _unexpected(request: Request, exc: Exception):
    log.exception("Lỗi không lường trước ở %s", request.url.path)
    return JSONResponse(status_code=500, content={
        "error": "server_error", "message": downloader.ERROR_MESSAGES["server_error"]})


# ---------------------------------------------------------------------------
# API
# ---------------------------------------------------------------------------

class InfoRequest(BaseModel):
    url: str = Field(..., examples=["https://www.youtube.com/watch?v=..."])


class DownloadRequest(BaseModel):
    url: str
    quality: str = Field("720", description="360, 720, 1080, best hoặc mp3")


@app.get("/health", tags=["Kiểm tra"])
def health():
    """Không cần mã truy cập – để mở bằng trình duyệt xem máy chủ còn sống."""
    return {
        "status": "OK",
        "server_version": SERVER_VERSION,
        "yt_dlp_version": yt_dlp.version.__version__,
    }


@app.get("/check", tags=["Kiểm tra"], dependencies=[Depends(require_key)])
def check():
    """App dùng để kiểm tra địa chỉ máy chủ + mã truy cập có đúng không."""
    return {"status": "OK", "server_version": SERVER_VERSION}


@app.post("/info", tags=["Tải video"], dependencies=[Depends(require_key)])
def info(req: InfoRequest):
    """Lấy tiêu đề, ảnh bìa, thời lượng, nguồn, các mức chất lượng."""
    try:
        return downloader.get_info(req.url)
    except AppError as e:
        if e.code not in ("invalid_url", "too_long", "live"):
            downloader.error_log.warning("LỖI %s | %s | %s", e.code, req.url, e.detail[:500])
        raise


@app.post("/download", tags=["Tải video"], dependencies=[Depends(require_key)])
def download(req: DownloadRequest):
    """Bắt đầu tải; trả về mã công việc (id) để hỏi tiến trình."""
    job = manager.submit(req.url, req.quality)
    return {"id": job.id, "status": job.status}


@app.get("/status/{job_id}", tags=["Tải video"], dependencies=[Depends(require_key)])
def status(job_id: str):
    """Trạng thái: queued (đang chờ) / downloading (đang tải) / done (xong) /
    error (lỗi) / cancelled (đã huỷ), kèm % tiến trình."""
    return manager.get(job_id).to_dict()


@app.get("/file/{job_id}", tags=["Tải video"], dependencies=[Depends(require_key)])
def get_file(job_id: str):
    """Tải file về. Hỗ trợ header Range để tải tiếp khi rớt mạng."""
    job = manager.get(job_id)
    if job.status != "done" or not job.file_path or not job.file_path.exists():
        raise AppError("not_ready")
    media = "audio/mpeg" if job.filename.endswith(".mp3") else "video/mp4"
    return FileResponse(job.file_path, media_type=media, filename=job.filename)


@app.delete("/file/{job_id}", tags=["Tải video"], dependencies=[Depends(require_key)])
def delete_file(job_id: str):
    """App gọi khi đã tải file về xong (xoá file tạm), hoặc khi bấm Huỷ."""
    manager.remove(job_id)
    return {"status": "deleted"}
