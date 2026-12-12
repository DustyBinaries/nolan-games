Balões de Sílabas for the GT-I5500B (portrait, touch only).

Balloons rise carrying syllables (MA, BO, TU...) and the app says and shows "Estoure o MA". Tap the balloon with that
syllable: it pops, +1 star, and a new syllable is asked (always one that is on screen). A wrong balloon shakes with a
buzz; after 3 wrong taps in a row the right balloons blink and the prompt is repeated. The prompt also repeats by
itself after ~9 s idle, or by tapping the blue bar at the top. Every 10 pops: fanfare and "Parabéns!".

Levels (title screen): Fácil = B M P T L, Médio adds C D F N V, Difícil adds G J R S Z (faster balloons too).
C and G only with A/O/U (no soft CE/CI/GE/GI). Stars are saved on the phone (prefs "balao"). Back returns to the title, then exits.

Spoken prompts: assets/audio/say_<syl>.wav ("Estoure o ma."), 71 clips generated with Piper (pt_BR-faber-medium), 16 kHz mono.
Played with MediaPlayer (SoundPool would exhaust Froyo's small sample memory). Missing clips are silently skipped.

Build with ./balao/build.sh, or ./balao/build.sh install with the phone plugged in. Not yet tested on the device.
