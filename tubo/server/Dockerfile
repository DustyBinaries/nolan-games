FROM python:3.13-slim

# ffmpeg converts videos/thumbnails; deno is the JS runtime yt-dlp uses to solve YouTube challenges.
RUN apt-get update \
    && apt-get install -y --no-install-recommends ffmpeg ca-certificates \
    && rm -rf /var/lib/apt/lists/*

COPY --from=denoland/deno:bin /deno /usr/local/bin/deno

WORKDIR /app

# server.py expects yt-dlp at /app/.venv/bin/yt-dlp
RUN python -m venv .venv && .venv/bin/pip install --no-cache-dir "yt-dlp[default]"

COPY server.py channels.json ./

ENV PORT=8080
EXPOSE 8080
VOLUME /app/cache

# unbuffered so logs show up in the cloud console
CMD ["python3", "-u", "server.py"]
