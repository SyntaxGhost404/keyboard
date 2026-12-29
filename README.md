# Jora

A two-language Android keyboard with a standalone companion app.

**[Download Jora 1.4 for Android](https://github.com/SyntaxGhost404/keyboard/raw/refs/heads/main/downloads/Jora-1.4.apk)** · [Release and SHA-256](https://github.com/SyntaxGhost404/keyboard/releases/tag/jora-v1.4) · Android 8.0 or later

Install 1.4 directly over 1.3 to keep your settings. The Jora APK contains both language packs, the keyboard, an optional Android spell checker and the settings app. The separate Gboard APK at the root of this repository is a reference file.

| English (UK) | বাংলা (বাংলাদেশ) |
| --- | --- |
| ![English QWERTY](docs/previews/english.png) | ![Bangla keyboard](docs/previews/bangla.png) |
| **Clipboard** | **Long-press actions** |
| ![Multiline previews](docs/previews/clipboard.png) | ![Paste, pin or delete a clip](docs/previews/actions.png) |
| **Emoji** | **Emoticons** |
| ![Scrolling emoji grid](docs/previews/emoji.png) | ![Classic text faces](docs/previews/emoticons.png) |

These are Android test renders with sample text. The system navigation area sits below the keyboard.

## Install

1. Install the signed Jora APK and open **Jora**.
2. Tap **Enable Jora**, turn it on in Android’s keyboard list, then return to the app.
3. Tap **Choose keyboard** and select **Jora**.
4. Use the typing pad to try it. Tap the globe for English (UK) QWERTY or বাংলা (বাংলাদেশ) বাংলা.

If you previously customised the keyboard, **Appearance → Use classic layout** selects Graphite at 100% height, puts emoji on long-press comma and restores the full-width layout. This leaves the dictionary and privacy settings alone.

For system spell checking, select Jora in Android’s spell checker settings as well. Android and individual apps decide whether to request this service.

## Typing

- Hold a key and slide for accents, digits, symbols and conjuncts. In বাংলা, tap ক then আ for কা. Hold a vowel for the alternate form.
- Swipe between letters to glide. Slide on the spacebar to move the cursor. Swipe left from backspace to delete words.
- Backspace immediately after an automatic correction to undo it. Grammar suggestions are applied only when selected.
- Swipe across suggestions to see more. During a prediction the last suggestions stay visible and cannot insert a stale word.
- In বাংলা the split arrows beside the spacebar insert a zero-width non-joiner. Hold for a joiner.
- Tap a clipboard card to paste the full text. Hold to pin, unpin or delete. Tap the pencil to select several clips or add a new one. Unpinned history expires after an hour.
- Hold a typed word to save it. Add shortcuts or paired spellings in **My dictionary**.
- Open the four squares for emoji, clipboard, text editing, resize, themes and one-handed or split layouts. Choose **GIFs** or **Stickers** for Tenor. Search in English or বাংলা, tap to insert, or hold to preview, favourite or insert a link. Try this in Jora’s typing pad.
- In the [expanded picker](docs/pickers.md), scroll freely across emoji categories or jump with the icons. Hold an emoji for variants. Tap the clock for recent GIFs or stickers, or hold it for favourites. The `:-)` tab includes 448 text faces.
- In Discord, the Discord icon beside Stickers opens [your server emoji](docs/discord.md). Use **Jora → Discord emoji → Connect & sync** to set it up. Tap a tile to insert its 48 px WebP link. In other apps, the same position opens text faces.

## What runs locally

Jora uses word indices prepared from the en-GB and bn-BD packs, a UK next-word model, a Bangla context graph and a combination of review rules and experimental English grammar inference. The keyboard has its own editor, gesture decoder and ranking logic. Quality is still being tested. There is no measured parity claim.

The [Tenor picker](docs/tenor.md) uses the internet for Tenor search and media only. The keyboard keeps typing and reaction inference on device. Turn the picker off, disable suggestions or clear saved media in **Privacy & data**. Search uses the public results from tenor.com and may change if Tenor updates its pages.

When connected, the Discord tab refreshes the server and emoji lists in the background and fetches visible thumbnails from Discord. Search and recent picks stay on the device. You can disconnect in **Discord emoji**.

The Translate tool sends a manually entered draft to Android's on-device translator on supported devices. If it is unavailable, a separate action lets you open the draft in Google Translate. Contact suggestions, personal learning and clipboard history are opt-in. Speech input depends on the installed Android recogniser and may use its network connection unless on-device speech is required. Replies are local suggestions for a message deliberately copied into the clipboard.

## Build

Open the project in Android Studio with Android SDK 36, or install JDK 21, Android SDK Platform 36, Build Tools 36.0.0 and Python 3.10+. Set `JAVA_HOME` and `ANDROID_HOME`, then run

```sh
python3 tools/build.py
bash tools/test.sh
```

The command-line build fetches two checksum-pinned LiteRT archives, generates a local signing key under `.local/` and writes `build/jora/Jora.apk`. Keep the local signing files private and back them up if you want to sign future builds. A locally signed build cannot update a differently signed APK.

The runtime assets are bundled. Optional regeneration uses `tools/prepare.py` with NumPy and marisa-trie, plus `tools/emoji.py` for the Unicode emoji and CLDR search data. The expression model and query tables can be regenerated with `tools/prepare_media.py` using marisa-trie and the full reference APK. Run `bash tools/test.sh --live` to test both languages against Tenor. Run Android unit tests from the app module in Android Studio. To test the model runtime independently, build the separate diagnostic APK with `python3 tools/build.py --probe`.

