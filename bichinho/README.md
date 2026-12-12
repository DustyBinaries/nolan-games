Bichinho: a pet that grows as Nolan reads. Portrait, touch only, Portuguese. Design: `jogo-leitura-design.svg` and `bichinho-estados.svg`.

Flow:
- First launch: he builds the pet's name with letter keys (tap a letter to hear it). Saved on the phone.
- Home: the pet (egg, baby, grown) asks for something in a speech bubble ("Estou com fome! QUERO A BANANA"). Tap the
  speaker/bubble/pet to hear the word. Tap Comer (food) or Brincar (toy), whichever matches. The other button only
  makes the pet say "hm?" (no penalty). Roupas opens the wardrobe (locked while it is an egg).
- Activity: picture + speaker + 3 options. A wrong pick just greys out; after 2 misses the right one bounces and the
  word is spoken. About 1 in 4 rounds (baby and up) the pet guesses wrong ("Pipo acha que e: PATO?") and Nolan teaches it.
- Reaction: the picture flies into the pet's mouth (food) or bounces beside it (toy). +2 coins (+1 if he missed first).
- Growth: points = right answers. 3 -> the egg cracks, 6 -> baby (words, "A BOLA"), 18 -> grown ("A BOLA AZUL" with
  the color shown on the picture). Each evolution gives a free item (baby: round glasses, grown: wizard hat).
- Wardrobe: hats, glasses and body colors, bought with coins. Tap an owned item to wear it.
- After 5 rounds the pet goes to sleep ("Ate amanha!"). "Acordar" gives 3 more rounds. No streaks, timers or sad states.

Data: `Words.java` (word, syllables, food/toy, gender, first stage). Each word needs `assets/img/<word>.png` and
`assets/audio/word_<word>.wav` (copied from letras/). Spaced repetition per word like the other games (prefs `b_<WORD>`).
Pet art is drawn in code (`Pet.java`), so eyes, mouth, arms, colors and accessories are swappable parts.

Build with ./bichinho/build.sh, or ./bichinho/build.sh install with the phone plugged in.
