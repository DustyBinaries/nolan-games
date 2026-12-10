Craft, a tiny Minecraft-style creative sandbox for the GT-I5500B (portrait), in 3D with OpenGL ES 1.1.

A 64x64x24 block world with hills, sand and trees. Walk around (with gravity and jumping) or fly, break blocks and
build with nine block types, including brick and see-through glass. The world and your position are saved automatically when you leave the game.

Controls:
- D-pad up/down: walk forward/back. D-pad left/right: turn. Dragging a finger on the screen also looks around.
- D-pad center: break the targeted block (outlined). Search: place the selected block.
- Hotbar (bottom): nine block slots, the selected one is highlighted. Tap a slot, or press Menu for the next one.
  Hold Menu: cycle view distance (8-48 blocks).
- Volume up: jump (fly mode: go up). Volume down: go down (fly mode only).
- Call: toggle walk / fly.

Notes for development:
- The mesh is built as raw bytes (GL_BYTE positions, GL_SHORT texture coordinates scaled by the texture matrix).
  Bulk-copying float[] into a direct FloatBuffer is 5-10x slower on Froyo, which made chunk rebuilds take ~45 ms.
- The HUD (top-left) shows FPS, worst frame, triangles, view distance, full/edit rebuild times and position. The same
  line goes to logcat under the tag `craft`.
- Save file: files/world.dat inside the app's data directory. Clear the app data to get a fresh world.

Build with ./craft/build.sh, or ./craft/build.sh install with the phone plugged in and USB debugging on.
