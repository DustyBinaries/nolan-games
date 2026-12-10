Tubo: a kid-safe YouTube player for the GT-I5500B (Android 2.2).

The phone can't talk to YouTube directly (Froyo only speaks TLS 1.0, and its decoder can't play modern
formats), so a small relay server on the laptop does the work. It only offers the channels listed in
server/channels.json: no search, no recommendations, no comments. Videos are downloaded with yt-dlp and
converted with ffmpeg to H.264 baseline 320x240 + AAC, then served over plain HTTP.

## Server (on the laptop)

Needs python3, ffmpeg and a venv with yt-dlp (already created in server/.venv; to recreate it:
`python -m venv server/.venv && server/.venv/bin/pip install yt-dlp`).

    ./tubo/server/run.sh        # listens on 0.0.0.0:8080 (PORT=9000 ./tubo/server/run.sh to change)

- Edit server/channels.json to choose channels. Each entry is {"id", "name", "url"}; the url can be a channel
  videos page (https://www.youtube.com/@Name/videos) or a playlist. Changes are picked up on the next channel list
  request; video listings are cached for 30 min (the newest 25 videos per channel).
- Converted videos are cached in server/cache/ (safe to delete to free space).
- If downloads start failing, YouTube changed something: `server/.venv/bin/pip install -U yt-dlp`.
- The laptop and the phone must be on the same network, and the firewall must allow port 8080.

## App (on the phone)

Channel list -> video list with thumbnails -> player. The first play of a video shows "Preparando o video..."
while the server downloads and converts it (seconds to a couple of minutes); replays are instant. The player is
landscape with the usual touch controls, and the back button returns to the list.

The Menu button on the channel screen sets the server address (default http://10.1.1.42:8080, the laptop's current
IP). If the phone says "Sem conexao", check the laptop is running the server and fix the address there.

Build with ./tubo/build.sh, or ./tubo/build.sh install with the phone plugged in and USB debugging on.
