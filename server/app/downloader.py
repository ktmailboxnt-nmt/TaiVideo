"""Phần lõi: lấy thông tin video và tải video bằng yt-dlp + ffmpeg.

Mỗi lần tải là một "công việc" (Job). Tối đa MAX_WORKERS công việc chạy
cùng lúc, số còn lại xếp hàng chờ.
"""

from __future__ import annotations

import json
import logging
import os
import re
import shutil
import subprocess
import threading
import time
import uuid
from concurrent.futures import ThreadPoolExecutor
from dataclasses import dataclass, field
from pathlib import Path

import yt_dlp
from yt_dlp.utils import DownloadError, ExtractorError

log = logging.getLogger("taivideo")
error_log = logging.getLogger("taivideo.loi")

DATA_DIR = Path(os.getenv("DATA_DIR", "/data"))
JOBS_DIR = DATA_DIR / "jobs"
MAX_WORKERS = int(os.getenv("MAX_WORKERS", "3"))
MAX_DURATION = int(os.getenv("MAX_DURATION_SECONDS", str(3 * 3600)))
FILE_TTL = int(os.getenv("FILE_TTL_SECONDS", "3600"))

STANDARD_QUALITIES = [360, 720, 1080]

# Thông báo lỗi tiếng Việt, dễ hiểu (mục 5 của SPEC).
ERROR_MESSAGES = {
    "invalid_url": "Link không hợp lệ hoặc không phải video",
    "private": "Video riêng tư hoặc cần đăng nhập, không tải được",
    "unavailable": "Trang này tạm thời không tải được, thử lại sau",
    "too_long": "Video dài quá 3 giờ, không tải được",
    "live": "Video đang phát trực tiếp, chờ phát xong rồi tải",
    "invalid_quality": "Mức chất lượng không hợp lệ",
    "not_found": "Không tìm thấy công việc này (có thể đã bị xoá)",
    "not_ready": "Video chưa tải xong trên máy chủ",
    "cancelled": "Đã huỷ",
    "server_busy": "Máy chủ đang bảo trì vài phút, thử lại sau",
    "server_error": "Máy chủ gặp lỗi, thử lại sau",
}


class AppError(Exception):
    def __init__(self, code: str, detail: str = ""):
        super().__init__(detail or code)
        self.code = code
        self.message = ERROR_MESSAGES.get(code, ERROR_MESSAGES["server_error"])
        self.detail = detail


class Cancelled(Exception):
    pass


# ---------------------------------------------------------------------------
# Tiện ích
# ---------------------------------------------------------------------------

_PRIVATE_HINTS = (
    "private", "login", "log in", "sign in", "cookies", "authentication",
    "members-only", "members only", "confirm your age", "age-restricted",
    "inappropriate for some users", "requires a", "not available to you",
    "permission",
)
_INVALID_HINTS = (
    "unsupported url", "is not a valid url", "no video could be found",
    "there's no video", "no video formats found", "no media found",
    "not a video", "unable to download webpage: http error 404",
    "http error 404",
)


def classify_error(exc: BaseException) -> str:
    """Đoán loại lỗi từ thông báo của yt-dlp."""
    msg = str(exc).lower()
    if "live event will begin" in msg or "is live" in msg or "premieres in" in msg:
        return "live"
    if any(h in msg for h in _PRIVATE_HINTS):
        return "private"
    if any(h in msg for h in _INVALID_HINTS):
        return "invalid_url"
    return "unavailable"


def validate_url(url: str) -> str:
    url = (url or "").strip()
    # Người dùng hay dán cả đoạn chữ có link ở giữa (ví dụ khi chia sẻ từ TikTok).
    m = re.search(r"https?://\S+", url)
    if not m:
        raise AppError("invalid_url", f"không có http(s) trong: {url!r}")
    return m.group(0).rstrip(".,;)\"'")


def safe_filename(title: str, ext: str) -> str:
    title = re.sub(r'[\\/:*?"<>|\x00-\x1f#%]+', " ", title or "")
    title = re.sub(r"\s+", " ", title).strip(" .")[:80].strip() or "video"
    return f"{title}.{ext}"


def source_name(info: dict) -> str:
    key = (info.get("extractor_key") or info.get("extractor") or "").lower()
    for name in ("YouTube", "Facebook", "TikTok", "Instagram", "Twitter", "Vimeo",
                 "Dailymotion", "Reddit", "Threads", "Bilibili", "Zalo"):
        if name.lower() in key:
            return name
    return info.get("extractor_key") or "Khác"


class _YdlLogger:
    """Chuyển thông báo của yt-dlp vào log của máy chủ (chỉ phần quan trọng)."""

    def debug(self, msg):
        pass

    def info(self, msg):
        pass

    def warning(self, msg):
        log.debug("yt-dlp: %s", msg)

    def error(self, msg):
        log.debug("yt-dlp lỗi: %s", msg)


def _base_opts() -> dict:
    return {
        "quiet": True,
        "no_warnings": True,
        "noplaylist": True,
        "socket_timeout": 30,
        "retries": 3,
        "fragment_retries": 3,
        "logger": _YdlLogger(),
        "noprogress": True,
        "cachedir": str(DATA_DIR / "cache"),
    }


def _extract(ydl: yt_dlp.YoutubeDL, url: str) -> dict:
    try:
        info = ydl.extract_info(url, download=False)
    except (DownloadError, ExtractorError) as e:
        raise AppError(classify_error(e), str(e)) from e
    if not info:
        raise AppError("invalid_url", "yt-dlp không trả về gì")
    # Một số link (bài đăng nhiều video) trả về danh sách: lấy video đầu tiên.
    if info.get("_type") == "playlist" or "entries" in info:
        entries = [e for e in (info.get("entries") or []) if e]
        if not entries:
            raise AppError("invalid_url", "danh sách rỗng")
        info = entries[0]
        if info.get("_type") in ("url", "url_transparent"):
            return _extract(ydl, info["url"])
    return info


def _check_limits(info: dict) -> None:
    if info.get("is_live") or info.get("live_status") in ("is_live", "is_upcoming"):
        raise AppError("live")
    duration = info.get("duration") or 0
    if duration > MAX_DURATION:
        raise AppError("too_long", f"thời lượng {duration}s")


def _available_qualities(info: dict) -> list[str]:
    """Các mức 360/720/1080 có sẵn. Mức tính theo cạnh ngắn của khung hình
    (video dọc 1080x1920 vẫn là 1080p)."""
    best = 0
    has_video = False
    for f in info.get("formats") or [info]:
        if f.get("vcodec") == "none":
            continue
        has_video = True
        w, h = f.get("width"), f.get("height")
        side = min(w, h) if (w and h) else (h or 0)
        best = max(best, side)
    if not has_video:
        return []
    if best == 0:
        # Không biết độ phân giải: chỉ cho chọn "tốt nhất".
        return ["best"]
    # Cho phép sai lệch nhỏ (ví dụ 1072p vẫn tính là 1080p).
    qualities = [str(q) for q in STANDARD_QUALITIES if best >= q * 0.95]
    return qualities or [str(STANDARD_QUALITIES[0])]


def get_info(url: str) -> dict:
    url = validate_url(url)
    with yt_dlp.YoutubeDL(_base_opts()) as ydl:
        info = _extract(ydl, url)
    _check_limits(info)
    qualities = _available_qualities(info)
    thumb = info.get("thumbnail")
    if not thumb and info.get("thumbnails"):
        thumb = info["thumbnails"][-1].get("url")
    return {
        "url": url,
        "title": info.get("title") or "Video",
        "thumbnail": thumb,
        "duration": info.get("duration"),
        "source": source_name(info),
        "uploader": info.get("uploader"),
        "qualities": qualities + ["mp3"],
    }


# ---------------------------------------------------------------------------
# Công việc tải
# ---------------------------------------------------------------------------

@dataclass
class Job:
    id: str
    url: str
    quality: str
    status: str = "queued"  # queued | downloading | done | error | cancelled
    stage: str = "waiting"  # waiting | downloading | converting | finished
    progress: float = 0.0
    error_code: str | None = None
    title: str | None = None
    source: str | None = None
    file_path: Path | None = None
    filename: str | None = None
    filesize: int | None = None
    created_at: float = field(default_factory=time.time)
    finished_at: float | None = None
    cancel_event: threading.Event = field(default_factory=threading.Event)

    @property
    def workdir(self) -> Path:
        return JOBS_DIR / self.id

    @property
    def active(self) -> bool:
        return self.status in ("queued", "downloading")

    def to_dict(self) -> dict:
        return {
            "id": self.id,
            "status": self.status,
            "stage": self.stage,
            "progress": round(self.progress, 1),
            "title": self.title,
            "source": self.source,
            "quality": self.quality,
            "filename": self.filename,
            "filesize": self.filesize,
            "error": self.error_code,
            "message": ERROR_MESSAGES.get(self.error_code) if self.error_code else None,
        }


class JobManager:
    def __init__(self) -> None:
        self.jobs: dict[str, Job] = {}
        self.lock = threading.Lock()
        self.executor = ThreadPoolExecutor(max_workers=MAX_WORKERS, thread_name_prefix="tai")
        self.accepting = True

    # --- quản lý -----------------------------------------------------------

    def start(self) -> None:
        # Xoá rác còn sót từ lần chạy trước.
        shutil.rmtree(JOBS_DIR, ignore_errors=True)
        JOBS_DIR.mkdir(parents=True, exist_ok=True)
        threading.Thread(target=self._cleanup_loop, daemon=True, name="don-dep").start()

    def submit(self, url: str, quality: str) -> Job:
        if not self.accepting:
            raise AppError("server_busy")
        url = validate_url(url)
        quality = (quality or "").lower().removesuffix("p")
        if quality not in [str(q) for q in STANDARD_QUALITIES] + ["best", "mp3"]:
            raise AppError("invalid_quality", quality)
        job = Job(id=uuid.uuid4().hex, url=url, quality=quality)
        with self.lock:
            self.jobs[job.id] = job
        self.executor.submit(self._run, job)
        return job

    def get(self, job_id: str) -> Job:
        job = self.jobs.get(job_id)
        if not job:
            raise AppError("not_found", job_id)
        return job

    def remove(self, job_id: str) -> None:
        """Huỷ (nếu đang chạy) và xoá file tạm của công việc."""
        job = self.get(job_id)
        job.cancel_event.set()
        if job.status == "queued":
            job.status = "cancelled"
            job.error_code = "cancelled"
        with self.lock:
            self.jobs.pop(job_id, None)
        if not job.active:
            shutil.rmtree(job.workdir, ignore_errors=True)
        # Nếu đang chạy, _run sẽ tự xoá khi thấy cancel_event.

    def busy(self) -> bool:
        """Còn việc đang chạy, hoặc còn file vừa xong mà app có thể chưa lấy về."""
        now = time.time()
        with self.lock:
            for job in self.jobs.values():
                if job.active:
                    return True
                if job.status == "done" and job.finished_at and now - job.finished_at < 15 * 60:
                    return True
        return False

    def _cleanup_loop(self) -> None:
        while True:
            time.sleep(60)
            try:
                self.cleanup()
            except Exception:  # pragma: no cover
                log.exception("Lỗi khi dọn file tạm")

    def cleanup(self) -> None:
        now = time.time()
        with self.lock:
            old = [j for j in self.jobs.values()
                   if not j.active and j.finished_at and now - j.finished_at > FILE_TTL]
            for j in old:
                self.jobs.pop(j.id, None)
        for j in old:
            shutil.rmtree(j.workdir, ignore_errors=True)
        if old:
            log.info("Đã xoá %d file tạm quá hạn", len(old))

    # --- chạy một công việc --------------------------------------------------

    def _run(self, job: Job) -> None:
        if job.cancel_event.is_set():
            return
        job.status = "downloading"
        job.stage = "downloading"
        job.workdir.mkdir(parents=True, exist_ok=True)
        try:
            self._download(job)
            job.status = "done"
            job.stage = "finished"
            job.progress = 100.0
            log.info("Tải xong: %s (%s) -> %s", job.url, job.quality, job.filename)
        except Cancelled:
            job.status = "cancelled"
            job.error_code = "cancelled"
            log.info("Đã huỷ: %s", job.url)
        except AppError as e:
            job.status = "error"
            job.error_code = e.code
            error_log.warning("LỖI %s | %s | %s", e.code, job.url, e.detail[:500])
        except (DownloadError, ExtractorError) as e:
            if job.cancel_event.is_set():
                job.status, job.error_code = "cancelled", "cancelled"
            else:
                job.status = "error"
                job.error_code = classify_error(e)
                error_log.warning("LỖI %s | %s | %s", job.error_code, job.url, str(e)[:500])
        except Exception as e:  # lỗi không lường trước
            job.status = "error"
            job.error_code = "server_error"
            error_log.exception("LỖI server_error | %s | %s", job.url, e)
        finally:
            job.finished_at = time.time()
            if job.status != "done" or job.id not in self.jobs:
                shutil.rmtree(job.workdir, ignore_errors=True)

    def _download(self, job: Job) -> None:
        totals: dict[str, float] = {}
        done: dict[str, float] = {}

        def hook(d: dict) -> None:
            if job.cancel_event.is_set():
                raise Cancelled()
            name = d.get("filename") or "?"
            if d["status"] == "downloading":
                total = d.get("total_bytes") or d.get("total_bytes_estimate") or 0
                if total:
                    totals[name] = total
                done[name] = d.get("downloaded_bytes") or 0
            elif d["status"] == "finished":
                size = d.get("total_bytes") or d.get("downloaded_bytes") or totals.get(name) or 1
                totals[name] = done[name] = size
            if totals:
                # Ước lượng: video và tiếng tải riêng; tổng hợp theo số byte.
                pct = 90.0 * sum(done.values()) / max(sum(totals.values()), 1)
                job.progress = max(job.progress, min(pct, 90.0))

        opts = _base_opts()
        opts.update({
            "outtmpl": str(job.workdir / "goc.%(ext)s"),
            "progress_hooks": [hook],
            "concurrent_fragment_downloads": 4,
        })
        if job.quality == "mp3":
            opts.update({
                "format": "bestaudio/best",
                "postprocessors": [{
                    "key": "FFmpegExtractAudio",
                    "preferredcodec": "mp3",
                    "preferredquality": "192",
                }],
            })
        else:
            sort = ["vcodec:h264", "acodec:aac", "ext:mp4:m4a"]
            if job.quality != "best":
                # "res" trong yt-dlp = cạnh ngắn; chọn mức lớn nhất không vượt quá.
                sort.insert(0, f"res:{job.quality}")
            opts.update({
                "format": "bv*+ba/b",
                "format_sort": sort,
                "merge_output_format": "mp4/mkv",
            })

        with yt_dlp.YoutubeDL(opts) as ydl:
            info = _extract(ydl, job.url)
            _check_limits(info)
            job.title = info.get("title") or "Video"
            job.source = source_name(info)
            if job.cancel_event.is_set():
                raise Cancelled()
            ydl.process_ie_result(info, download=True)

        if job.cancel_event.is_set():
            raise Cancelled()

        src = _find_output(job.workdir)
        if job.quality == "mp3":
            final = src
            ext = "mp3"
        else:
            job.stage = "converting"
            final = job.workdir / "video.mp4"
            _to_h264_aac(src, final, job)
            if src != final:
                src.unlink(missing_ok=True)
            ext = "mp4"

        job.file_path = final
        job.filename = safe_filename(job.title, ext)
        job.filesize = final.stat().st_size


def _find_output(workdir: Path) -> Path:
    files = [p for p in workdir.iterdir()
             if p.is_file() and not p.name.endswith((".part", ".ytdl", ".json", ".temp"))
             and ".part-Frag" not in p.name]
    if not files:
        raise AppError("unavailable", "không thấy file sau khi tải")
    return max(files, key=lambda p: p.stat().st_size)


def _probe(path: Path) -> dict:
    out = subprocess.run(
        ["ffprobe", "-v", "error", "-show_streams", "-show_format", "-of", "json", str(path)],
        capture_output=True, text=True, check=True,
    ).stdout
    return json.loads(out)


def _to_h264_aac(src: Path, dst: Path, job: Job) -> None:
    """Đảm bảo file là MP4 với hình H.264 + tiếng AAC để mọi điện thoại phát được.
    Nếu đã đúng chuẩn thì chỉ đóng gói lại (rất nhanh), không mã hoá lại."""
    meta = _probe(src)
    streams = meta.get("streams", [])
    video = next((s for s in streams if s.get("codec_type") == "video"
                  and not (s.get("disposition") or {}).get("attached_pic")), None)
    audio = next((s for s in streams if s.get("codec_type") == "audio"), None)
    if video is None:
        raise AppError("invalid_url", "file tải về không có hình")
    duration = float(meta.get("format", {}).get("duration") or 0)

    cmd = ["ffmpeg", "-y", "-hide_banner", "-loglevel", "error", "-nostats",
           "-progress", "pipe:1", "-i", str(src), "-map", "0:v:0"]
    if video.get("codec_name") == "h264" and video.get("pix_fmt") in ("yuv420p", "yuvj420p"):
        cmd += ["-c:v", "copy"]
    else:
        cmd += ["-c:v", "libx264", "-preset", "veryfast", "-crf", "22",
                "-pix_fmt", "yuv420p", "-profile:v", "high",
                # Kích thước phải là số chẵn với yuv420p.
                "-vf", "scale=trunc(iw/2)*2:trunc(ih/2)*2"]
    if audio is not None:
        cmd += ["-map", "0:a:0"]
        if audio.get("codec_name") == "aac":
            cmd += ["-c:a", "copy"]
        else:
            cmd += ["-c:a", "aac", "-b:a", "192k"]
    cmd += ["-movflags", "+faststart", "-f", "mp4", str(dst)]

    proc = subprocess.Popen(cmd, stdout=subprocess.PIPE, stderr=subprocess.PIPE, text=True)
    stderr_buf: list[str] = []
    threading.Thread(target=lambda: stderr_buf.extend(proc.stderr), daemon=True).start()
    assert proc.stdout is not None
    for line in proc.stdout:
        if job.cancel_event.is_set():
            proc.kill()
            proc.wait()
            raise Cancelled()
        if line.startswith("out_time_us=") and duration > 0:
            try:
                sec = int(line.split("=", 1)[1]) / 1_000_000
            except ValueError:
                continue
            job.progress = max(job.progress, 90.0 + 9.9 * min(sec / duration, 1.0))
    if proc.wait() != 0:
        raise RuntimeError("ffmpeg lỗi: " + "".join(stderr_buf)[-1000:])


manager = JobManager()
