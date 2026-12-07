Controls on the GT-I5500B:
- Steering: the D-pad, trackball or swiping on the screen all turn the snake. It can't reverse straight into
  itself.
- Start and pause: tap the screen, or press D-pad center or the search button. Tap again to resume after a pause
  or a game over.
- Autopause: the game pauses by itself if the app leaves the foreground.

Gameplay choices:
- Walls wrap: the snake goes through one edge and comes out the other, so he doesn't die on a wall. It only loses
  by hitting its own tail. This was my choice for a young player. It's an easy change if you'd rather have solid
  walls.
- Speed: the snake speeds up a little with each apple.
- Best score: it's saved on the phone between sessions.
- Grid: 15 columns wide, with the rows worked out from the screen height.

To install it with the phone plugged in and USB debugging on, run ./snake/build.sh install. Running
./snake/build.sh on its own just rebuilds the APK.

The code is in snake/src/com/nolan/snake/. The build script signs with SHA1, since Froyo can't verify SHA-256
signatures, and creates a throwaway debug.keystore on first run.
