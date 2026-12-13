Studio for Nolan: a tiny FL Studio-style beat maker. Runs in landscape.

- **Channel Rack**: 8 channels x 16 steps (Bumbo, Caixa, Palmas, Hat, Hat aberto, Tom, Baixo, Synth). Tap or drag across steps to toggle them.
- **Piano Roll** (top-right button): pick the notes of the Baixo and Synth channels (A minor pentatonic, 12 rows). Tap/drag to draw; tap a note again to erase. Tap a key on the left to hear it.
- Play/Stop, BPM 60-200 (hold + or - to repeat), 4 patterns (1-4).
- Tap a channel name to hear it; the green LED mutes/unmutes the channel.
- MENU button clears the current pattern. The song is saved automatically when you leave.
- All sounds are synthesized at startup (no audio files). Audio is mixed in real time on one `AudioTrack`.
- Single-touch only on this phone.

Build with ./studio/build.sh, or ./studio/build.sh install with the phone plugged in.
Not yet tested on the device (none connected when written): check timing/latency and note pitch.
