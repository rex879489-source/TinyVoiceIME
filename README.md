# TinyVoiceIME: offline voice typing keyboard input for Android

Offline speech-to-text for Android in Hindi, English and many more languages. Hold the mic, speak, release, and the text lands where your cursor is.

It is a voice-only input method (voice IME), so you keep your own keyboard and use this from its mic key.

## Features

- On-device speech recognition with TinyASR and LiteRT. The network is only needed to download language models.
- Over 70 languages, including Hindi (हिंदी), switchable from the voice panel.
- Hold to talk, with a voice-reactive animation.
- Live transcription inside the app with **Listen**.
- Turn audio and video files into text with **Open file**, or share them to the app. Play the recording and follow the highlighted words.
- Share the transcribed text with other apps.
- Import model files or a zip that are already on your phone.
- Also provides an Android speech recognition service for apps that use it.
- Black AMOLED theme with your system accent color (Android 12+).

## Install

Needs Android 8 or newer on an arm64 phone.

1. Download `TinyVoiceIME.apk` from [Releases](../../releases/latest).
2. Open the app.
3. Choose a language and tap **Download** (or import it, see below).
4. Tap **Listen** once and allow the microphone.
5. Enable TinyVoiceIME in your system keyboard settings.
6. Tap the mic key on your keyboard.

Keyboards that switch to Android's voice input method can use it. Some keyboards only use their own voice typing.

## Models

Models come from [litert-community/TinyASR](https://huggingface.co/litert-community/TinyASR) on Hugging Face. If that download fails, the app uses the copy in this repository's [Models release](../../releases/tag/models).

The app runs on the GPU when it can, and otherwise on the CPU with a different encoder file.

### Saved copy and import

On Android 10 or newer, each finished download is also saved as a zip in `Download/TinyVoiceIME/`. It stays after you uninstall the app.

To import, choose the language, tap **Import model**, and pick its zip or its separate files. If Android says access is blocked, open the file picker menu, choose your phone's name, then the `Download` folder.

## Build

```
./gradlew assembleRelease
```

GitHub Actions builds and publishes an APK on every push to `main`.

To keep the same signature across builds, add a repository secret named `SIGNING_KEYSTORE_BASE64` with a base64 keystore (alias `androiddebugkey`, passwords `android`):

```
keytool -genkeypair -keystore my.keystore -storepass android -keypass android -alias androiddebugkey -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=TinyVoiceIME"
base64 -w0 my.keystore
```

Without the secret, each build is signed with a new key, and you must uninstall the old app before installing a new one.

The **Copy models to a release** workflow fills the `models` release. Run it again from the Actions tab if the model files change.

## Credits and license

Based on the `tinyasr` app from [LiteRT-Models](https://github.com/rex879489-source/LiteRT-Models/tree/main/tinyasr). Models are from [litert-community/TinyASR](https://huggingface.co/litert-community/TinyASR). Code is under the Apache License 2.0, see [LICENSE](LICENSE); check the model page for model terms.
