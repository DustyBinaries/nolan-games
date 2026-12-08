Puppy Boxes, a gentle Sokoban for a 6-year-old: push every wooden box onto a yellow star.

Controls on the GT-I5500B:
- Touch: swipe or drag anywhere to walk (one step per cell dragged), or just tap the side of the puppy you want
  him to step towards.
- D-pad or trackball: walk. Menu button or D-pad center: undo a step. Search button: restart the level.
- On-screen buttons: the orange arrows go to the previous or next level (the next one only once it's unlocked),
  green is undo, red is restart.
- After a level is solved, tap the screen (or press D-pad center) to go on.

Gameplay choices:
- Nothing can be lost: no timer, no move limit, no game over. Undo has no limit, and the box he pushed into a
  corner comes back with it. The level number is the only text, so he can play without reading.
- 15 hand-made levels, from a single straight push to a few real puzzles. Each one was checked with a solver, so all of them
  are solvable. They live in Levels.java if you want to add more (# wall, . star, $ box, @ puppy, * box on a
  star).
- Progress: the levels he has unlocked and the level he's on are saved on the phone. After the last one it starts
  again from level 1.

To install it with the phone plugged in and USB debugging on, run ./sokoban/build.sh install. Running
./sokoban/build.sh on its own just rebuilds the APK.

The code is in sokoban/src/com/nolan/sokoban/. The build script signs with SHA1, since Froyo can't verify SHA-256
signatures, and creates a throwaway debug.keystore on first run.
