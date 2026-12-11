Letras: literacy games for Nolan, in Portuguese. Portrait, touch only.

- Sons das Letras: a big letter is shown and he taps the picture that starts with it (3 choices). A wrong pick
  greys out, a right pick shows the word with its first letter in red. Tap the letter to hear it again.
- Monte a Palavra: a picture and empty slots. He taps the letter tiles in order to spell the word. A wrong tile
  flashes red and stays. Tap the picture to hear the word again.
- Complete a Palavra: a picture and the word with one letter or syllable missing (GA_O); he picks the missing piece from 3 choices. Syllables are in Words.SYL (same order as LIST).
- Stars: one per right answer or finished word, saved on the phone. The Back button returns to the menu.
- Words: one per starting letter (A to Z where Portuguese has a good picture word). Edit src/.../Words.java and
  add assets/img/<word>.png (96x96) to add more. C and Q are never offered together, since both start with a "k" sound.

Spoken audio: generated with Piper (pt_BR-faber-medium voice). To replace a clip, put a WAV file in assets/audio/ named letter_a.wav ... letter_z.wav and
word_bola.wav ... (lowercase word, no accents) in assets/audio/ and rebuild. Without any clips the games only use
the synthesized chimes (right, wrong, fanfare).

Build with ./letras/build.sh, or ./letras/build.sh install with the phone plugged in.

Spaced repetition: each word has a box 0-5 per game (saved on the phone as `s_<WORD>` / `b_<WORD>` in prefs "letras").
Right on the first try moves it up a box; any mistake drops it two boxes. Chance of being shown is 32>>box
(32, 16, 8, 4, 2, 1), so mastered words still come back, just rarely.
