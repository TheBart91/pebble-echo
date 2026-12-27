# Pebble Echo

**Turn your Pebble Time 2 into an Echo on your wrist.**
Say a command to the watch, or pick one of your favourites, and one of your Amazon Echo devices carries it out as if you had said it out loud: lights, plugs, thermostats, music, timers, questions… everything Alexa can do.

[Italiano](README.it.md) · [Support the project on Ko-fi](https://ko-fi.com/thebart91)

<p align="center"><img src="store/banner-720x320.png" alt="Pebble Echo" width="540"></p>

## Why I made it

I wanted to control my smart home from the wrist **without Home Assistant, a Raspberry Pi or any other device running at home**. If you have an Echo, you already have everything you need: Pebble Echo talks to Alexa directly from your phone, so there is no server to set up and no account to hand over to anyone. Your Pebble simply becomes one more way to talk to your Echo.

## What you need

- A **Pebble Time 2** with the Pebble app by Core Devices on an **Android 11+** phone.
- An **Amazon account with at least one Echo** (or another Alexa device) set up in the Alexa app.
- The two free apps:
  - the **watch app** Pebble Echo (Pebble Appstore, or the `.pbw` file in [Releases](https://github.com/TheBart91/pebble-echo/releases/latest));
  - the **Android app** Pebble Echo (`.apk` in [Releases](https://github.com/TheBart91/pebble-echo/releases/latest)) on the phone paired with the watch.

## Setup

1. **Install the Android app** from the `.apk`: open it on the phone and allow installing apps from your browser or file manager when asked.
2. Open Pebble Echo, check the **Amazon country** and tap **Sign in with Amazon**. You sign in on Amazon's own page, inside the app: your password goes to Amazon only.
3. **Choose the Echo** that will carry out your commands (you can change it from the watch too).
4. **Install the watch app** and open it: a blue background means it is connected to the phone and ready.

## On the watch

| Button | Action |
|---|---|
| SELECT, or a tap on the screen | say a command (dictation) |
| UP | favourite commands |
| DOWN | choose the Echo |

The shape in the middle blinks while the command is sent, then a "sent" animation confirms it; the Echo answers out loud. A grey background means the phone can't be reached (Bluetooth off, Android app closed) or that you need to sign in again in the app.

In the Android app you can:
- edit the **favourite commands** (up to 12) and try them with a tap;
- turn on **Start already listening**: when the watch app opens, dictation starts right away. Put Pebble Echo on a Quick Launch button and a long press is all it takes to speak to Alexa.

The app follows the phone language: English, or Italian.

## Privacy

- **No servers of mine**: the watch talks to the Android app over Bluetooth, and the Android app talks directly to Amazon.
- The sign-in happens on Amazon's page. The app keeps only the access token Amazon gives it, stored on your phone; *Sign out of Amazon* deletes it.
- Nothing is collected or shared: no analytics, no ads.

## Good to know

Pebble Echo uses the same **unofficial** access as the Alexa app (the one used by projects like alexa-remote2). It works today, but Amazon can change it at any time: if that happens, the app may stop working until it gets an update. Tested with Amazon Italy; the United States, United Kingdom, Germany, France and Spain are supported too. If you try one of them, let me know how it goes.

## Building from source

- **Android app** (`android-app/`, Kotlin, no AndroidX): JDK 17 and the Android SDK, then `gradlew assembleDebug` (or `assembleRelease`; release signing data is read from outside the project, see `app/build.gradle.kts`). All the Amazon calls are in `AlexaApi.kt`.
- **Watch app** (`pebble-app/`, C, no PebbleKit JS): built with [CloudPebble](https://cloudpebble.repebble.com) or the Pebble SDK, platform `emery`. Message keys, in this order: `cmd`, `text`, `list`, `sel`, `state`, `lang`.
  The `.pbw` must then declare the Android companion app (`companionApp` in `appinfo.json`), so that the Pebble app delivers watch messages to it:
  `powershell -ExecutionPolicy Bypass -File tools\add-companion.ps1 -In <downloaded.pbw> -Out pebble-echo.pbw`

## Support

Pebble Echo is free and open source. If you find it useful, you can [buy me a coffee on Ko-fi](https://ko-fi.com/thebart91) ☕.
Bugs and ideas: [GitHub issues](https://github.com/TheBart91/pebble-echo/issues).

## License

[MIT](LICENSE).

Pebble Echo is an independent project, **not affiliated with or endorsed by Amazon**. Amazon, Alexa and Echo are trademarks of Amazon.com, Inc. or its affiliates; Pebble is a trademark of its respective owner. They are named here only to say what the app works with.

The sign-in flow follows the work of [alexa-cookie2](https://github.com/Apollon77/alexa-cookie) by Apollon77 (MIT). The "sent" animation comes from [pebble-examples/pdc-sequence](https://github.com/pebble-examples/pdc-sequence) (MIT, © 2015 Pebble Technology).
