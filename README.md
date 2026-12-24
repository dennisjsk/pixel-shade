# PixelShade

A Pixel / Android 17 style notification shade for Samsung phones running One UI. It replaces Samsung's panel without root, using an accessibility service, with optional Shizuku support for system toggles. The design follows Material Design 3 (Material You), with colours taken from your system theme, or your own accent colour.

Built and tested on a Galaxy S23 Ultra (One UI 8, Android 16). Other Samsung phones may work but haven't been tried.

## Why I built this

Samsung's panel has tiles I never use, like SmartThings, and no version of One UI before 8.5 lets you remove them. But upgrading bumps the phone's bootloader version (the "bit") to 9/A, which blocks downgrading and disables bootloader unlocking for good. I didn't want to give that up just to clean up a panel, so I built my own instead.

> I believe taking bootloader unlocking away from phones people have already bought is wrong. If Samsung launched a new model without it, buyers could decide before paying. Removing it from a device after the sale changes the deal without asking, and the downgrade lock means there's no going back. Owners are left with a bad choice: keep a phone that no longer gets security updates, or give up a feature they paid for. Locking only new models would have been the fair way to do it.
>
> Google is heading the same way, requiring that even apps installed from outside the Play Store come from developers it has verified. I think Android is moving away from the freedom that made it worth choosing in the first place. To learn more, see [Keep Android Open](https://keepandroidopen.org/).

I'm not an Android developer. This app was built with [Claude](https://claude.com/claude-code): Claude wrote the code while I described what I wanted and tested every change on my phone. Expect rough edges, and feel free to open an issue.

## Features

- **Pixel-style panel** that follows your finger when you swipe down from the status bar. It has a collapsed and an expanded state and a blurred background.
- **Quick settings tiles:** Wi-Fi, Bluetooth, mobile data, airplane mode, location, hotspot, NFC, Do Not Disturb, sound mode, flashlight, auto-rotate, dark mode, battery saver, Eye comfort shield, Extra dim, camera and mic access, Caffeine, screen recorder, Quick Share, developer options and more.
- **Custom tiles:** reorder, hide, or resize tiles (1×1 or 2×1), and add shortcuts to any app.
- **Brightness slider** with an adaptive brightness button.
- **Media controls:** a carousel for every active media session, with a wavy seek bar and an output switcher.
- **Notifications:** grouped, expandable cards with swipe to dismiss, action buttons, inline reply, suggested replies, snooze and Clear all.
- **Home-screen swipe:** One UI Home's and Lawnchair's "swipe down for notifications" gestures open PixelShade too.
- **Settings:**
  - **Quick pull down:** a swipe on the left or right side of the status bar opens the full panel at once.
  - **Block shade on lock screen:** Samsung's shade closes as soon as it's pulled down on the lock screen.
  - **Accent colour:** follow the system's Material You colours, or pick your own colour and contrast level.
  - **Backup and restore:** save your settings to a file and load them back.
- **About page** with the installed version and a link to check GitHub for updates. PixelShade has no internet permission, so it never connects anywhere itself.

## Screenshots

<p>
  <img src="readme-screenshots/s1.webp" width="32%" alt="Collapsed panel with notifications">
  <img src="readme-screenshots/s2.webp" width="32%" alt="Expanded panel with brightness slider, tiles and media controls">
  <img src="readme-screenshots/s3a.webp" width="32%" alt="App permissions">
</p>
<p>
  <img src="readme-screenshots/s3b.webp" width="32%" alt="Panel settings and backup">
  <img src="readme-screenshots/s4.webp" width="32%" alt="Editing tiles">
  <img src="readme-screenshots/s5.webp" width="32%" alt="Hidden tiles and app shortcuts">
</p>

## Requirements

- A Samsung phone on One UI 8 (Android 13 or later is the minimum).
- [Shizuku](https://shizuku.rikka.app/) (optional), running. It's only needed for the Wi-Fi, Bluetooth, mobile data, airplane mode, location, NFC and battery saver tiles. Restart it after every reboot.

## Installation

1. Download the latest APK from the [Releases](https://github.com/dennisjsk/pixel-shade/releases) page, or build it yourself (see [Building](#building)).
2. Open the APK on your phone and install it. Android will ask you to allow installs from your browser or file manager.
3. Allow restricted settings. Android blocks accessibility services for apps installed from outside an app store. Try turning on PixelShade's accessibility service once, then go to **Settings → Apps → PixelShade → ⋮ → Allow restricted settings**. The option only appears after that first attempt.

## Setup

Open PixelShade and grant each permission in the list:

1. **Accessibility service:** catches the swipe down and draws the panel.
2. **Modify system settings:** needed for brightness and auto-rotate.
3. **Do Not Disturb access:** needed for the DND and sound tiles.
4. **Notification access:** needed for notifications and media controls.
5. **Nearby devices:** shows connected Bluetooth devices.
6. **Shizuku:** needed for network and system toggles.

## Limitations

- **Lock screen:** PixelShade only runs while the phone is unlocked. On the lock screen, Samsung's shade is still used, unless you turn on "Block shade on lock screen".
- **Home-screen gestures:** when you open the panel from the home screen, it opens straight to the collapsed state and can't follow your finger.
- **Missing toggles:** Wireless PowerShare and the performance profile can't be controlled by apps.

## Building

You need JDK 17 or later and the Android SDK.

```sh
./gradlew installRelease
```

Without a `keystore.properties` file in the project root, the release build is signed with your local debug key, so you can install it straight from your computer. It can't be installed over the APK from the Releases page; uninstall that first.

## License

[GPL-3.0](LICENSE)
