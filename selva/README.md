# Aventura na Selva

Jungle platformer inspired by Pitfall. Collect the key, open the treasure chest at the end of each of 3 levels.

- Logical 240x320 framebuffer (HUD 24 px, world 16x16 tiles / 256 px, controls 40 px) scaled to the screen, no filtering.
- All sprites/tiles are drawn in code (`Art.java`), levels are built in `Level.java`.
- Controls: left/right/PULAR buttons (multi-touch if the panel supports it; otherwise the last direction is kept
  for a few frames when jumping). Tapping the game area also jumps. D-pad left/right + up/center work too.
- Vines: hold jump to climb, release to slide down slowly.
- Enemies: scorpion and snake can be stomped (+100); gator can only be avoided. Spikes, water and falling cost a life.
  Falling/water respawns at the last safe ground; hearts give extra lives (max 5).
- Best score is saved in prefs "selva".

Build with ./selva/build.sh, or ./selva/build.sh install with the phone plugged in. Untested on device so far.
