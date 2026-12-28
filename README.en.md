# PocketPad

[简体中文](README.md) · **English**

A fork of [Dathaze20/PocketPad](https://github.com/Dathaze20/PocketPad), maintained by wondersus. Versions 2.11.0 through 2.18.2 belong to this fork.

Turn your Android phone into a Bluetooth gamepad. Pair it directly with a compatible computer or TV, then use the touchscreen to play. Hosts that support standard Bluetooth gamepads need no companion app.

**[Download v2.13.0 for Android](https://github.com/wondersus/PocketPad/releases/download/v2.13.0/PocketPad-2.13.0.apk)** · [Setup and pairing](docs/INSTALL.md#english) · [Listen to the clicks](https://github.com/wondersus/PocketPad/releases/download/v2.13.0/PocketPad-2.13.0-clicks.wav)

![PocketPad in landscape with two analog sticks, shoulder controls and a directional pad on a solid background](docs/screenshots/rotate-pad.png)

## 2.18.2 preview

[Android APK](https://github.com/wondersus/PocketPad/releases/download/v2.18.2/PocketPad-2.18.2.apk) · [Windows x64 receiver](https://github.com/wondersus/PocketPad/releases/download/v2.18.2/PocketPad-USB-2.18.2-Windows-x64.zip) · [Release notes](https://github.com/wondersus/PocketPad/releases/tag/v2.18.2)

**Faster response after pauses.** While the gamepad has focus, PocketPad refreshes the last accepted controller state during short gaps. Refreshes stop in settings and in the background. Idle power use may increase while the pad is visible.

**Fewer stalls during fast input.** A dedicated Bluetooth worker now handles the next report and any retries without waiting for a UI callback after each send. Keyboard releases also get a turn during continuous stick movement. Report IDs, pairing identity and mappings are unchanged.

**Short gestures count.** Brief D-pad directions are read from batched touches. With ABXY sliding enabled, lifting directly over the next key registers the final press and release.

**Back off from full throttle.** Enable **Pad → Tuning → Triggers → Racing mode**. Pull LT or RT down and watch the pressure bar. If you drag past full travel, slide back from wherever your thumb is to reduce pressure. Lift to release.

![LT near half pressure while RT is at rest](docs/screenshots/trigger-pressure.png)

Trigger travel adjusts to the available screen space. Quick pulls retain their peak more reliably. Small movements near a stick step or D-pad boundary are less likely to cause chatter. In the shooter layout, dragging upward while holding fire or aim keeps the button pressed.

**Slide from A to B without lifting your thumb.** You can start in a gap and slide onto a key. Slip back into the center or lift to release. For a chord, use two fingers.

**Prefer taps?** Turn off **Settings → Pad → Slide across ABXY**. The switch is on by default. Changes apply immediately and persist between launches. The D-pad keeps working in either mode.

**Feel each change.** ABXY presses and D-pad turns give a short pulse. Holding still does not repeat it. Adjust vibration separately under **Pad → Sound & vibration**.

![The Slide across ABXY switch in Pad settings](docs/screenshots/slide-buttons-en.png)

**Switch with one tap.** A fresh launch starts in landscape. Tap the rotate icon next to the connection status to play upright. Tap again to go back. This works independently of Android auto-rotate and leaves the system setting alone. Returning from another app keeps your current grip.

The same shortcut appears in the settings header. You can also use **Pad → Tuning → General → Portrait grip**. Settings keep the open tab when you switch. Categories sit on the left in wide windows and along the bottom in narrow ones. Large screens and split-screen windows can restrict rotation. The layout follows the available window.

<p align="center">
  <img src="docs/screenshots/rotate-landscape.png" width="68%" alt="Landscape settings">
  <img src="docs/screenshots/rotate-portrait.png" width="21%" alt="Portrait settings">
</p>

**Racing mode** lives under **Pad → Tuning → Triggers**. Hold LT or RT, pull down to add pressure and slide back up to ease off. The response curve gives you finer control near zero and full throttle. The two triggers work independently. Their caps move just a little, and the bars show the actual output. Releasing a finger immediately sends zero while the cap springs back.

The default is full pressure on tap. Upgrading keeps the existing switch. The touch shooter layout always uses tap-to-fire.

**Portrait grip** keeps the main controls close to your thumbs. Custom positions are preserved.

<img src="docs/screenshots/portrait-trigger.png" width="202" alt="Portrait mode in Pure Black, with RT pulled halfway">

[Scan to install the Android APK](docs/qr/v2.18.2/PocketPad-2.18.2.apk-QR.png) · [All four QR codes](docs/qr/v2.18.2)

Select **Style → Pure Black** for a true black background and grayscale controls. Your previous background stays available when you switch back.

![Pure Black controller rendered on Android](docs/screenshots/pure-black.png)

The optional **Link → USB cable** mode needs USB debugging, ADB, the Windows receiver and the [retired ViGEmBus driver](https://docs.nefarius.at/projects/ViGEm/End-of-Life/). Use Bluetooth to avoid installing these components. Authorize only a trusted PC. You can run `Test-USB.cmd` to check data transfer without the driver. The USB transport was tested on a real cable with an Android 13 phone and a Mac. Windows gameplay and driver compatibility remain unverified.

## Turn a stick to hear the clicks

Roll either stick in a circle. You’ll hear a light click about every 30 degrees, or twelve steps per slow turn. Return to center to start fresh. Small movements stay quiet, and fast turns skip excess clicks so the sound keeps up with your thumb.

Buttons have a short, distinct tap. A stick reaching the rim or a trigger hitting full travel gives a deeper bump. The three original sounds play locally. Rotation clicks don’t trigger a vibration on every step.

Under **Settings → Pad → Sound & vibration**, choose the volume and vibration strength independently, or turn either off. You can also disable vibration at the limits of stick and trigger travel. On Android 13 and later, ABXY and the D-pad simulate physical buttons. Other ordinary buttons and earlier versions of Android follow the system touch feedback setting. Only the virtual controls produce feedback. Menus, sliders and the layout editor stay quiet.

![English Sound and vibration panel with separate controls for click volume, vibration strength and end stops](docs/screenshots/feedback-en.png)

## Make it fit

- **Six layouts.** Preview a layout, move individual buttons and resize them to fit your reach. Portrait and landscape layouts leave room for the display cutout reported by Android.
- **Two independent sticks.** Tune the center dead zone, sensitivity and response curve separately. Try a gentler right stick for small aiming corrections.
- **Analog triggers.** Tap for full pressure or switch to racing mode and slide down to accelerate or brake gradually.
- **A quieter screen.** Choose from seven color palettes in the preview and four solid backgrounds. Hold the preview control to see the result on your pad.
- **Two languages.** Use the language button at the top of Settings to choose English, Simplified Chinese or the system default.

## Connect and play

1. Use a phone running **Android 9 or later** with Bluetooth HID Device support. This is the Android feature that lets a phone act as an input device.
2. Turn on Bluetooth, grant the requested nearby device permissions and tap the Bluetooth status at the top of the pad.
3. Make the phone discoverable, add it from the host’s Bluetooth menu and confirm the pairing code on both devices. If already paired, choose the host from the paired device list.
4. On Windows, press **Win + R**, enter `joy.cpl` and open the controller’s **Properties → Test** page. Check both sticks, both triggers and the buttons before launching a game.

After a successful connection, PocketPad remembers the host. If the link drops, it retries up to seven times with increasing delays. Disconnecting manually stops automatic retries.

### Compatibility and limits

PocketPad presents a standard Bluetooth HID gamepad. The Xbox-style layout changes the touchscreen controls. Games that require Microsoft XInput may ignore the pad, and some TVs filter out phones during pairing. Feedback comes from your touches. Games cannot send rumble commands to the phone.

Background mode can keep the Bluetooth link active while the screen is off. Android battery restrictions can interrupt it, and a locked touchscreen cannot receive game input. You can keep the display awake during play.

## What we tested

- In two runs on one Android phone and Mac, peak latency across 520 presses fell from 269.2 ms in 2.18.1 to 54.5 ms in 2.18.2. Stick starts above 100 ms fell from 20 to 0 out of 40. Timing runs from software touch injection to report reception on the Mac. Results vary by device and radio conditions.

- In 2.18.1, **570 unit tests** passed in each build and **17 device tests** passed on Android 13. A simulated receiver accepted all 30 button transitions while UI callbacks were paused. In the same test 2.18.0 sent one before callbacks resumed and delivered 25 in total. Wireless packet loss and end-to-end latency were not measured.

- In 2.18.0, **565 unit tests** passed in each build. Android 13 passed 14 UI and input tests plus one USB transport test. In USB monitoring, both triggers dropped from 255 to 243 after reversing 30 pixels past full travel. The same motion stayed at 255 on 2.17.0. Both builds returned to zero on release. We did not measure Bluetooth latency or test Windows games in this round.

- In 2.17.0, **553 unit tests** passed in each build and **12 device tests** passed on Android 13. Tests covered swipes in both orientations, batched touches, multi-finger handoff and switch persistence. On the signed build we checked A-to-B slides with the switch both ways and verified ABXY and D-pad vibration events in the system log. No Windows game was tested in this round.

- In 2.16.0, **549 unit tests** passed in each build. **9 device tests** passed on Android 13, including cold start, rotation shortcuts, activity recreation, keeping settings open, and rendering six layouts in both orientations. We also checked the grip toggle in both languages. System auto-rotate was on and remained unchanged.
- In 2.15.0, **548 unit tests** passed in each Android build, with **8 device tests** on Android 13. We checked independent trigger travel, six portrait layouts at seven window sizes, multitouch, app resume, Pure Black and USB reports. On the signed build, simulated gestures sent progressive LT and RT values over USB to a Mac, reaching 255 and returning to zero on release.
- In 2.14.0, **546 unit tests** passed in each Android build. Six layouts passed the grayscale rendering check. Eight receiver tests passed, including a USB integration test.
- In 2.13.0, **541 unit tests** passed in both debug and release builds.
- **Three device tests** passed on an Android 13 phone, covering five-finger input in portrait and landscape, simultaneous stick rotation and recovery after returning from the background.
- **Still unverified** on this fork are Windows and TV gameplay, real host reconnection, a live connection through screen lock, end-to-end latency and battery life.

## Build from source

Use JDK 17 and Android SDK 36. From the repository root, run the following on macOS or Linux.

```sh
./gradlew :app:testDebugUnitTest :app:assembleDebug
```

On Windows, use `gradlew.bat` in place of `./gradlew`. The debug APK appears at `app/build/outputs/apk/debug/app-debug.apk`. It uses a separate application ID from the signed release. Release signing keys are kept outside this repository.

## Credits and licensing

[wondersus/PocketPad](https://github.com/wondersus/PocketPad) is an independent fork of [Dathaze20/PocketPad](https://github.com/Dathaze20/PocketPad/tree/ea58a16) v2.10.0. Thanks to Dathaze20 for the original Android controller and Bluetooth implementation. The rhythm of the rotation clicks was inspired by the [iPod classic Click Wheel](https://cdsassets.apple.com/live/6GJYWVAV/user/ma1195_ipod_classic_160gb_user_guide.pdf#page=9).

PocketPad is distributed under the [MIT License](LICENSE). The bundled Google Sans subset is covered by the [SIL Open Font License](app/src/main/assets/licenses/GoogleSans-OFL.txt). See the [privacy policy](docs/PRIVACY_POLICY.md) for details about permissions and local data.
