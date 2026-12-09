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
