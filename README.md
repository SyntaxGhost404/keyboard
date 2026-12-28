# Jora

A two-language Android keyboard with a standalone companion app.

**[Download Jora for Android](https://github.com/SyntaxGhost404/keyboard/releases/latest)** • Android 8.0 or later

Choose the Jora APK under **Assets**. It contains both language packs, the keyboard, an optional Android spell checker and the settings app. The separate Gboard APK at the root of this repository is a reference file.

## Install

1. Install the signed Jora APK and open **Jora**.
2. Tap **Enable Jora**, turn it on in Android’s keyboard list, then return to the app.
3. Tap **Choose keyboard** and select **Jora**.
4. Use the typing pad to try it. Tap the globe for English (UK) QWERTY or বাংলা (বাংলাদেশ) বাংলা.

For system spell checking, select Jora in Android’s spell checker settings as well. Android and individual apps decide whether to request this service.

## Typing

- Hold a key and slide for accents, digits, symbols and conjuncts. In বাংলা, tap ক then আ for কা. Hold a vowel for the alternate form.
- Swipe between letters to glide. Slide on the spacebar to move the cursor. Swipe left from backspace to delete words.
- Backspace immediately after an automatic correction to undo it. Grammar suggestions are applied only when selected.
- Hold a typed word to save it. Add shortcuts or paired spellings in **My dictionary**.
- Open the four squares for emoji, clipboard, text editing, resize, themes and one-handed or split layouts. GIFs and stickers are reserved for a future Tenor decision. Neither uses a provider.

## What runs locally

Jora uses word indices prepared from the en-GB and bn-BD packs, a UK next-word model, a Bangla context graph and a combination of review rules and experimental English grammar inference. The keyboard has its own editor, gesture decoder and ranking logic. Quality is still being tested. There is no measured parity claim.

The app has no internet permission. Contact suggestions, personal learning and clipboard history are opt-in. Speech input depends on the installed Android recogniser and may use its network connection unless on-device speech is required. Replies are local suggestions for a message deliberately copied into the clipboard.

## Build

Open the project in Android Studio with Android SDK 36, or install JDK 21, Android SDK Platform 36, Build Tools 36.0.0 and Python 3.10+. Set `JAVA_HOME` and `ANDROID_HOME`, then run

```sh
python3 tools/build.py
bash tools/test.sh
```

The command-line build fetches two checksum-pinned LiteRT archives, generates a local signing key under `.local/` and writes `build/jora/Jora.apk`. Keep the local signing files private and back them up if you want to sign future builds. A locally signed build cannot update a differently signed APK.

The runtime assets are bundled. Optional regeneration uses `tools/prepare.py` with NumPy and marisa-trie, plus `tools/emoji.py` for the Unicode emoji and CLDR search data. Run Android unit tests from the app module in Android Studio. To test the model runtime independently, build the separate diagnostic APK with `python3 tools/build.py --probe`.

