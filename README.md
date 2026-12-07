# DeadZone Keyboard: an Android keyboard for a broken touchscreen

**Touchscreen not working on one side? Cracked screen with a dead zone?**
DeadZone Keyboard maps which parts of your Android screen still respond to touch, then puts the
keyboard (and, optionally, your home screen icons) **only where your finger still works**.

**▶ Live demo & download: https://neo37.github.io/deadzone-keyboard/**

![DeadZone Keyboard: a neon green keyboard on the working half of a cracked screen](docs/og.png)

## Why

A cracked phone often still *shows* everything, but part of the touchscreen is dead, so you can't
reach half the keys of a normal keyboard. DeadZone Keyboard was built for a Xiaomi 15T whose whole left
half stopped responding. It keeps that phone usable until it gets repaired.

## Features

- **Touchscreen dead-zone test**: a full-screen grid. Swipe over it and cells that register touch turn green.
  Save with **Volume −** (start over with **Volume +**), so you never need a dead button.
- **Keyboard that avoids dead zones**: rows skip dead stripes, keys use only live columns.
- **Manual placement**: left edge, right edge and lift from the bottom (percent of screen).
- **Tall keys** (2–8 grid cells) to make up for a narrow working area.
- **Semi-transparent overlay**: the app stays visible underneath, taps outside keys pass through.
- **Neon green** labels and outlines with adjustable outline thickness, label height and label width.
- **Edit row**: Select all · Copy · Cut · Paste · ◀ ▶ cursor keys (auto-repeat).
- English QWERTY + Russian ЙЦУКЕН, numbers & symbols, Shift / Caps Lock, auto-capitalisation, backspace repeat, multi-touch.
- **DeadZone Home**: an optional launcher that keeps all app icons in the working half (clock on the dead half).
- ~60 KB, framework-only (no libraries), **no internet permission**, no ads, no tracking.
- UI in English, or Russian on Russian-language phones.

## Install

1. Download the APK from [Releases](https://github.com/neo37/deadzone-keyboard/releases/latest) and open it on the phone.
2. Open **DeadZone Keyboard → Touchscreen test**, paint the whole grid, press **Volume −**.
3. **Enable the keyboard in Settings**, then **Switch to this keyboard**.
4. Optional: **Set DeadZone Home as the home screen**.

> If a button you need is inside the dead zone, connect a USB mouse/keyboard via OTG or mirror the phone
> with [scrcpy](https://github.com/Genymobile/scrcpy) just for the setup.

Requires **Android 11+**.

## Build

```bash
# JDK 17+ and Android SDK (platform 36) required
echo "sdk.dir=$ANDROID_HOME" > local.properties
./gradlew assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

## How it works

- `TestActivity` records every touch point (including historical samples) into a 27×60 grid of the
  physical screen. Short gaps between samples of the same finger are filled in; long jumps are not, because they
  usually mean the finger crossed a dead zone.
- `KeyboardView` (an `InputMethodService` view) lays rows out bottom-up in screen coordinates. A row goes
  into the first band whose live columns can fit its keys. Keys split only the live columns, so a key can never land on a
  dead cell. An unfinished test map (< 25 % live) is ignored.
- `onComputeInsets` reports the keys as the only touchable region and does not shrink the app, which is what
  makes the semi-transparent overlay work.
- `HomeActivity` is a minimal launcher with a grid of icons in the live half.

## License

MIT © n36.ai
