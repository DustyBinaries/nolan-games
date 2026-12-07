# Android 2.2 (Froyo, API 8)

Device: GT-I5500B

## Older SDK

- API 8 Platform [android.jar](https://dl.google.com/android/repository/android-2.2_r03.zip)

### Legacy Build-Tools archive (aapt, dx, zipalign)

- [Linux](https://dl.google.com/android/repository/build-tools_r21.1.2-linux.zip) (or build-tools_r23.0.3-linux.zip)
- [Windows](https://dl.google.com/android/repository/build-tools_r21.1.2-windows.zip) (or build-tools_r23.0.3-windows.zip)

### Platform-Tools (adb)

- [Linux](https://dl.google.com/android/repository/platform-tools_r21-linux.zip)
- [Windows](https://dl.google.com/android/repository/platform-tools_r21-windows.zip)

### JDK 8 (Required for Java 1.6 Bytecode)

Froyo's Dalvik VM cannot parse Java 8+ bytecode (class file version 52.0+). Modern JDKs (JDK 17/21) removed support for -source 1.6 -target 1.6. Install JDK 8 (such as Eclipse Temurin 8 from adoptium.net) so you can pass -source 1.6 -target 1.6 to javac.

## SDK install

```
android-froyo-sdk/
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

Check install:

Run ./build-tools/21.1.2/aapt version and ./build-tools/21.1.2/dx --version to
confirm they execute without missing shared library errors.

Run javac -version to confirm you are invoking 1.8.0_xxx.

Plug in the phone (with Settings > Applications > Development > USB debugging
enabled) and run ./platform-tools/adb devices to confirm your device serial
appears.
