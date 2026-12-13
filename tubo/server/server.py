#!/usr/bin/env python3
"""Tubo relay: curated YouTube channels -> plain HTTP + 320x240 H.264 for Android 2.2.

Only channels listed in channels.json are reachable; only videos seen in those
listings can be fetched. Usage: ./run.sh  (listens on 0.0.0.0:8080)
"""
import hmac, json, os, re, subprocess, sys, threading, time, urllib.request
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

HERE = os.path.dirname(os.path.abspath(__file__))
CACHE = os.path.join(HERE, "cache")
YTDLP = os.path.join(HERE, ".venv", "bin", "yt-dlp")
PORT = int(os.environ.get("PORT", "8080"))
# Optional shared secret. When set, every request must be /<TOKEN>/..., so the app's
# server address is simply http://host/<TOKEN> and the app needs no changes.
# Optional YouTube cookies (Netscape format) to get past the "confirm you're not a bot" block.
COOKIES = os.path.join(HERE, "cookies.txt")
COOKIE_ARGS = ["--cookies", COOKIES] if os.path.exists(COOKIES) else []
TOKEN = os.environ.get("TUBO_TOKEN", "")
LIST_TTL = 30 * 60
PER_CHANNEL = 25
ID_RE = re.compile(r"^[A-Za-z0-9_-]{11}$")
os.makedirs(CACHE, exist_ok=True)

lock = threading.Lock()
listings = {}      # channel id -> (time, [videos])
allowed = set()    # video ids seen in listings
jobs = {}          # video id -> "working" | "ready" | "error: ..."


def channels():
    with open(os.path.join(HERE, "channels.json")) as f:
        return json.load(f)


def list_channel(cid):
    ch = next((c for c in channels() if c["id"] == cid), None)
    if ch is None:
        return None
    with lock:
        hit = listings.get(cid)
        if hit and time.time() - hit[0] < LIST_TTL:
            return hit[1]
    out = subprocess.run(
        [YTDLP, "--flat-playlist", "--playlist-end", str(PER_CHANNEL), "-J", ch["url"]],
        capture_output=True, text=True, timeout=120)
    if out.returncode != 0:
        raise RuntimeError(out.stderr[-300:])
    vids = []
    for e in json.loads(out.stdout).get("entries", []):
        if e and ID_RE.match(e.get("id", "")):
            vids.append({"id": e["id"], "title": e.get("title") or e["id"],
                         "duration": int(e.get("duration") or 0)})
    with lock:
        listings[cid] = (time.time(), vids)
        allowed.update(v["id"] for v in vids)
    return vids


def video_path(vid):
    return os.path.join(CACHE, vid + ".mp4")


def prepare(vid):
    """Download + transcode in the background; idempotent."""
    with lock:
        if os.path.exists(video_path(vid)):
            jobs[vid] = "ready"
        if jobs.get(vid) in ("working", "ready"):
            return
        jobs[vid] = "working"
    threading.Thread(target=_work, args=(vid,), daemon=True).start()


def _work(vid):
    raw = os.path.join(CACHE, vid + ".raw.%(ext)s")
    try:
        dl = subprocess.run(
            [YTDLP, "-f", "best[height<=480]/bv*[height<=480]+ba/best", "-o", raw,
             "--no-playlist"] + COOKIE_ARGS + [ "https://www.youtube.com/watch?v=" + vid],
            capture_output=True, text=True, timeout=1800)
        src = next((os.path.join(CACHE, f) for f in os.listdir(CACHE)
                    if f.startswith(vid + ".raw.")), None)
        if dl.returncode != 0 or not src:
            raise RuntimeError("download: " + dl.stderr[-200:])
        tmp = video_path(vid) + ".part.mp4"
        ff = subprocess.run(
            ["ffmpeg", "-y", "-loglevel", "error", "-i", src,
             "-vf", "scale=320:240:force_original_aspect_ratio=decrease,pad=320:240:(ow-iw)/2:(oh-ih)/2",
             "-c:v", "libx264", "-profile:v", "baseline", "-level", "1.3",
             "-b:v", "350k", "-maxrate", "400k", "-bufsize", "800k", "-r", "15",
             "-c:a", "aac", "-b:a", "64k", "-ac", "2", "-ar", "44100",
             "-movflags", "+faststart", tmp],
            capture_output=True, text=True, timeout=3600)
        os.remove(src)
        if ff.returncode != 0:
            raise RuntimeError("ffmpeg: " + ff.stderr[-200:])
        os.rename(tmp, video_path(vid))
        state = "ready"
    except Exception as e:
        state = "error: %s" % e
        print(vid, state, file=sys.stderr)
    with lock:
        jobs[vid] = state


def thumb(vid):
    p = os.path.join(CACHE, vid + ".jpg")
    if not os.path.exists(p):
        data = urllib.request.urlopen("https://i.ytimg.com/vi/%s/mqdefault.jpg" % vid, timeout=20).read()
        r = subprocess.run(["ffmpeg", "-loglevel", "error", "-i", "-", "-vf", "scale=96:72",
                            "-f", "mjpeg", "-"], input=data, capture_output=True)
        if r.returncode != 0:
            raise RuntimeError("thumb")
        open(p, "wb").write(r.stdout)
    return open(p, "rb").read()


def chan_thumb(cid):
    """Channel avatar, 64x64 JPEG, cached on disk."""
    ch = next((c for c in channels() if c["id"] == cid), None)
    if ch is None:
        return None
    p = os.path.join(CACHE, "chan-" + cid + ".jpg")
    if not os.path.exists(p):
        out = subprocess.run([YTDLP, "--flat-playlist", "--playlist-items", "0", "-J", ch["url"]],
                             capture_output=True, text=True, timeout=120)
        if out.returncode != 0:
            raise RuntimeError(out.stderr[-300:])
        url = next((t["url"] for t in json.loads(out.stdout).get("thumbnails", [])
                    if t.get("id") == "avatar_uncropped"), None)
        if not url:
            raise RuntimeError("no avatar")
        data = urllib.request.urlopen(url, timeout=20).read()
        r = subprocess.run(["ffmpeg", "-loglevel", "error", "-i", "-", "-vf", "scale=64:64",
                            "-f", "mjpeg", "-"], input=data, capture_output=True)
        if r.returncode != 0:
            raise RuntimeError("chan thumb")
        open(p, "wb").write(r.stdout)
    return open(p, "rb").read()


class H(BaseHTTPRequestHandler):
    def log_message(self, fmt, *a):
        sys.stderr.write("%s %s\n" % (self.client_address[0], fmt % a))

    def send_bytes(self, code, body, ctype, extra=None):
        self.send_response(code)
        self.send_header("Content-Type", ctype)
        self.send_header("Content-Length", str(len(body)))
        for k, v in (extra or {}).items():
            self.send_header(k, v)
        self.end_headers()
        self.wfile.write(body)

    def send_json(self, obj, code=200):
        self.send_bytes(code, json.dumps(obj, ensure_ascii=False).encode("utf-8"),
                        "application/json; charset=utf-8")

    def do_GET(self):
        path, _, query = self.path.partition("?")
        if TOKEN:
            prefix = "/" + TOKEN
            if not (path == prefix or path.startswith(prefix + "/")) or \
                    not hmac.compare_digest(path[:len(prefix)], prefix):
                return self.send_json({"error": "not found"}, 404)
            path = path[len(prefix):] or "/"
        try:
            if path == "/channels":
                return self.send_json([{"id": c["id"], "name": c["name"]} for c in channels()])
            m = re.match(r"^/chanthumb/([\w-]+)$", path)
            if m:
                data = chan_thumb(m.group(1))
                if data is None:
                    return self.send_json({"error": "no channel"}, 404)
                return self.send_bytes(200, data, "image/jpeg", {"Cache-Control": "max-age=86400"})
            m = re.match(r"^/videos/([\w-]+)$", path)
            if m:
                vids = list_channel(m.group(1))
                return self.send_json(vids) if vids is not None else self.send_json({"error": "no channel"}, 404)
            m = re.match(r"^/(thumb|prepare|status|video)/([A-Za-z0-9_-]{11})(?:\.\w+)?$", path)
            if not m or m.group(2) not in allowed:
                return self.send_json({"error": "not found"}, 404)
            kind, vid = m.groups()
            if kind == "thumb":
                return self.send_bytes(200, thumb(vid), "image/jpeg", {"Cache-Control": "max-age=86400"})
            if kind == "prepare":
                prepare(vid)
                kind = "status"
            if kind == "status":
                if os.path.exists(video_path(vid)):
                    return self.send_json({"state": "ready"})
                return self.send_json({"state": jobs.get(vid, "idle")})
            return self.serve_video(vid)
        except Exception as e:
            print("error", self.path, e, file=sys.stderr)
            self.send_json({"error": str(e)[:200]}, 500)

    def serve_video(self, vid):
        p = video_path(vid)
        if not os.path.exists(p):
            return self.send_json({"error": "not ready"}, 404)
        size = os.path.getsize(p)
        start, end = 0, size - 1
        rng = self.headers.get("Range")
        m = rng and re.match(r"bytes=(\d*)-(\d*)", rng)
        if m:
            if m.group(1):
                start = int(m.group(1))
                if m.group(2):
                    end = min(int(m.group(2)), size - 1)
            elif m.group(2):
                start = max(0, size - int(m.group(2)))
        if start > end:
            return self.send_bytes(416, b"", "video/mp4", {"Content-Range": "bytes */%d" % size})
        self.send_response(206 if m else 200)
        self.send_header("Content-Type", "video/mp4")
        self.send_header("Accept-Ranges", "bytes")
        self.send_header("Content-Length", str(end - start + 1))
        if m:
            self.send_header("Content-Range", "bytes %d-%d/%d" % (start, end, size))
        self.end_headers()
        try:
            with open(p, "rb") as f:
                f.seek(start)
                left = end - start + 1
                while left > 0:
                    chunk = f.read(min(65536, left))
                    if not chunk:
                        break
                    self.wfile.write(chunk)
                    left -= len(chunk)
        except (BrokenPipeError, ConnectionResetError):
            pass


if __name__ == "__main__":
    print("Tubo relay on port %d" % PORT)
    ThreadingHTTPServer(("0.0.0.0", PORT), H).serve_forever()
