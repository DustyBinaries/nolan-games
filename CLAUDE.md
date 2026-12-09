# Retro Android Games

This repository will be a collection of retro games for my son (Nolan).

I gave him an old smartphone (Samsung GT-I5500B) and will be making educational games for him to play.

## Retro SDK

./android-froyo-sdk is where the legacy sdk is installed.

```
android-froyo-sdk/
├── jdk8u514-b01/ # JDK 8
├── platforms/
│   └── android-8/          # Extracted contents of android-2.2_r03.zip
│       └── android.jar
├── build-tools/
│   └── 21.1.2/             # Extracted contents of build-tools_r21.1.2-*.zip
│       ├── aapt
│       ├── dx
│       └── zipalign
└── platform-tools/         # Extracted contents of platform-tools_r21-*.zip
    └── adb
```

## About the device (Samsung GT-I5500B)

This device has hardware buttons:
- home
- menu
- back
- search
- call and cancel call buttons
- volume
- D-pad

Hardware/software specs (verified via adb):
- OS: Android 2.2 (Froyo), API 8, build VJJP7
- CPU: ARM1136 (ARMv6, `armeabi` only, VFP, no NEON), ~600 MHz, Qualcomm MSM7227 (`msm7k`)
- GPU: Qualcomm Adreno 200 (`libGLESv1_CM_adreno200.so`, `libGLESv2_adreno200.so`)
- OpenGL ES: 2.0 (`ro.opengles.version` = 0x20000), ES 1.x also available
- RAM: ~184 MB total (~10 MB free at idle); Dalvik heap limit 24 MB per app
- Screen: 240x320 (QVGA), 120 dpi (ldpi), portrait
- 3D: feasible with `GLSurfaceView` + raw GLES10/GLES20 (no engine libs); keep scenes low-poly, small power-of-two textures, avoid per-frame allocations

## Lessons learned (for future agents)

Workflow that works (see `slide/` or `gravity/` as the template):
- Each game is a folder with `AndroidManifest.xml`, `build.sh` (copy one and `sed` the name), `res/drawable-{ldpi,mdpi,hdpi}/icon.png` (36/48/72 px), `src/com/nolan/<game>/`, `README.md`. Install with `./<game>/build.sh install`; launch with `adb shell am start -n com.nolan.<game>/.MainActivity`.
- Source icon is `icons/svg/<game>.svg` (96x96); make PNGs with `rsvg-convert -w N -h N`.
- Games draw on a fixed 240x360 world scaled to the screen (`scale = min(w/240, h/360)`), via a `View` + `Handler` loop at ~33 ms. UI text is Brazilian Portuguese.
- Must build with JDK 8 `-source 1.6 -target 1.6` and sign with SHA1 digests (Froyo can't verify SHA-256). `build.sh` already handles both.

Device facts discovered:
- `adb shell dumpsys sensorservice` does not exist on Froyo, and `/system/etc/permissions` has no sensor XMLs. Check hardware via `/dev` and `/sys/class/input/*/name` instead.
- Sensors present: accelerometer (`/dev/accelerometer`, `/dev/bma_accel`, Bosch BMA) and e-compass (`/dev/ecompass_ctrl`, input `ecompass_data`). Use `SensorManager` with `TYPE_ACCELEROMETER` (API 3+).
- `adb shell screencap` is not permitted (permission denied), so you can't screenshot the running app. Verify with `ps`, `logcat -d`, and by asking the user to look. The `AndroidRuntime: setted feature` log lines are Samsung noise, not errors; grep for `FATAL|Exception` instead.
- `adb install` prints `rm failed for -f, Read-only file system` after `Success`; harmless.
- The agent cannot tilt or touch the phone, so tilt/axis behaviour is untested until the user tries it. Gravidade uses the standard mapping (ball force = -ax, +ay); if wrong on this unit, flip signs in `GravityView.step()`.

Pitfalls hit while building:
- Hand-drawn tile levels are easy to get wrong (missing border row, unreachable stars, wrong star count). Validate them with a quick BFS script over the Java string arrays before building.
- Don't use special glyphs (e.g. "↻", "★") in `drawText`; the old Droid font may lack them. Draw stars with a `Path` and use plain ASCII/Latin text.
- Tilt games need calibration: users hold the phone at different angles, so average the sensor for ~1 s at level start as the "flat" pose, add a dead zone, and low-pass filter the readings.
- Use sub-stepped circle-vs-tile collision (4 substeps, speed cap) so the ball can't tunnel through 20 px walls.
- Keep `edit` of the working directory in mind: after `cd gravity` the shell's cwd persists, so use absolute paths or `cd` back to the repo root.
