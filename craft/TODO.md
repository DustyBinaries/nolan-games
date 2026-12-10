# Craft TODO

Ideas and known gaps, roughly in the order I'd do them.

## Next
- [x] Hotbar: a row of block slots at the bottom (tap a slot or press Menu to select), with more block types
      (brick and glass added; glass is see-through)
- [ ] More block types: water (needs transparency plus flow or at least a flat surface), snow, flowers, torches
- [ ] Bigger world (128x128 or more): needs chunk streaming or a smaller view distance, and a larger save file
- [ ] Day/night cycle: sky color, fog color and a brightness multiplier on the vertex colors
- [ ] Sound effects: break/place clicks, footsteps (SoundPool, small OGG/WAV files)

## Polish and gaps
- [ ] "New world" option (today you clear the app data to start over)
- [ ] Edits still cost ~20-35 ms (one chunk rebuild): rebuild only the changed 8x8x8 slice, or build off the GL thread
- [ ] Verify jump height and corner cases of walking collision by hand on the phone
- [ ] Per-face ambient occlusion or simple per-vertex light for depth
- [ ] Bigger hotbar icons (they are 16 px native); a block name label when selecting
- [ ] Try OpenGL ES 2.0 (the Adreno 200 driver supports it) if the fixed-function path becomes limiting
