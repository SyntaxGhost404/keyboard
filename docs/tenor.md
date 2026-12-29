# Tenor in Jora

## Try it

1. Open the four-square menu on Jora and choose **GIFs** or **Stickers**. Both tabs also appear below emoji.
2. Tap the search pill, type in English or বাংলা, then press the search key. Search text stays in the keyboard. Tapping a completion also submits that phrase.
3. Tap a result to insert it. Hold it to preview, favourite or insert a Tenor link. Tap the clock for recent items or hold it for favourites. The two tabs keep separate lists.
4. Jora’s **Typing pad** can display the selected media. Tap the picture to remove it. In another app, the available actions depend on the types that editor accepts.

**Privacy & data** controls the picker, on-device reaction suggestions and stored data. Disable Tenor there to hide GIFs and stickers. The [Discord emoji tab](discord.md) has its own settings. Passwords, private mode and fields that opt out of personalised input disable the picker. The editor text used for reaction suggestions stays local. Opening a tab fetches featured or trending cards, submitting a search sends that query, and visible previews and selected files load from Tenor. A search suggestion only becomes a request when selected.

[Picker layout and gestures](pickers.md) explains the independent panel size, category controls and the scrollable gallery.

## What came from Gboard

The reference was the full 80,171,144-byte ARM64 Gboard 18.8.4.1022711984 APK. Its SHA-256 matches the Git LFS object `0c2da69d8ec8bbbd6ac765f1946048eaa74184ffa1993d4eea62dc1bfcb6af8c`. The following observations apply to that build. Obfuscated names may change in a later version.

| Gboard evidence | Behaviour | Jora implementation |
| --- | --- | --- |
| `GifKeyboardM2`, `GifSearchKeyboard`, `StickerSearchKeyboard` | Separate browse and query states, categories and sticker-specific results | `Board` owns the search draft and language switching. `TenorPanel` owns the gallery and action sheet. |
| `rpf`, `rps`, `rph`, `rqe` | Tenor search, featured items, trending terms, categories, autocomplete and share registration. Requests distinguish language, region, aspect range, filters, result count and cursor. Sticker searches request the sticker filter. | `TenorClient` requests only Tenor pages and image hosts. It sets en-GB or bn-BD and selects the GIF or sticker format. There is no share tracking. |
| `rpm`, `rpz` | Different small and full GIFs and transparent GIF/PNG sticker variants. Results have an ID, description, link, formats, tags and flags. | `TenorPage` reads public cards in display order. It keeps IDs as strings since they can exceed signed 64-bit range. `TenorImages` selects a representation for the current editor. |
| `rpx`, `rpt`, `ImageFileDatabase_Impl`, `ImageFileCleanupWorker` | Persistent cache and expiry. The examined flags give categories 24 hours and trending terms one hour. | Jora caches searches for an hour, media detail entries for a day and image data for up to seven days. Cache trimming is bounded to 48 MiB and 300 files, with cleanup on writes. |
| `AnimateOnVisibleAndSelectedImageView` | Animation follows visibility and selection | Native animated drawables play in visible cells. Holding a result pauses the grid. Android 8 uses the GIF decoder. |
| `fyg`, `fyj`, expression model manifest in DEX | The expression pack supplies language-dependent concepts, thresholds, rules, mappings and a LiteRT graph | `TenorHints` uses the original English graph, vocabulary and recovered tables. Jora combines the predictions with explicit English and Bengali matches. |
| `TenorAnimationJni` and its renderer | Render a dynamic art template to an image | This is separate from fetching a GIF or a sticker. Ordinary media playback uses Android image decoders. |

The GIF and sticker buttons use vector paths from the APK resources `hPW.xml` and `nZR.xml`. The favourite outline comes from `5Hq.xml`. The filled state derives from the same path.

## Model and search

[The manifest named in the APK](https://www.gstatic.com/android/keyboard/modelpack/transformer_expression/2022041306/superpacks_manifest.json) points to the English expression pack `2022041306_en`. `tools/prepare_media.py` checks the manifest, the 12-file archive and the model before producing the three bundled assets. It reconstructs the ID permutation in the compressed symbol tables and extracts the protobuf records.

- The unchanged 2,085,008-byte model has SHA-256 `a95afbb6eb6b8f5ab1779c1cd46698c5eb6dc96dd97f81058463c49d5f3fb263`.
- `expression.tokens` contains 15,529 entries. Jora feeds a 10-integer input with a start token, up to nine words and right padding.
- `expression.tsv` includes 105 model concepts, display names, emoji mappings, the query sets, 1,227 query mappings, and full and suffix rules. Trailing tabs preserve empty mapping fields.
- The graph exposes outputs of length 3, 105 and 6. Jora uses the trigger and emotion scores. The six semantic values do not identify 1,227 queries directly. Jora uses its own ranking for reaction chips, including the pack’s 0.57 trigger threshold. It does not apply the separate 0.873 Tenor query threshold to emotion scores.
- Test inputs produced `sun` for “good morning”, `coffee` for “I need coffee” and `waving` for “hello”. Bengali input stays in its original script when submitted. Bengali completions and reaction aliases are local rules. The downloaded expression graph is English.

Google [retired its third-party Tenor API on 30 June 2026](https://support.google.com/tenor/answer/10455265?hl=en). Gboard’s first-party request pipeline and Jora’s transport differ. Jora reads the public results on [tenor.com](https://tenor.com/) and downloads the selected file from Tenor’s media servers. It runs no page scripts and embeds no Google client keys or alternative GIF services. This limits each query to the public page of results. Tenor may change the markup, ranking, filtering or availability. Gboard’s authenticated paging, server-side autocomplete and dynamic art are outside this build.

## Android handoff

The gallery reads small previews. On a GIF tap, the public detail page identifies the full GIF. For stickers the displayed transparent GIF and animated WebP retained alpha in testing. The default social sharing GIF had an opaque background. The picker prefers animated WebP when a sticker recipient supports it, and otherwise uses the displayed transparent GIF. A PNG-only recipient gets an explicit still-image option. A text-only editor gets **Insert link**. The keyboard never submits a message.

`JoraService` rechecks the active editor and advertised types, finishes composition and calls [InputConnection.commitContent](https://developer.android.com/develop/ui/views/touch-and-input/image-keyboard). A non-exported provider exposes only the selected random filename through a read grant. Its URI expires after 24 hours. Switching fields cancels pending work. Favourites and the last 36 inserted items per tab store card metadata locally. The cache may evict the media itself.

## Verification

Run `bash tools/test.sh` for offline engine, parser and cache tests. Add `--live` to exercise Tenor directly with English and Bengali queries. Run the Android unit tests for native rendering, grants, cancellation, private fields and editor input. The optional recorded-media test uses local captures supplied through `JORA_TENOR_CAPTURES`. No downloaded reaction images are included in the APK or committed as test data.

On 28 December 2026, live requests for “hello” and “ধন্যবাদ” each returned 49 GIFs and 49 stickers. Both queries produced downloadable full GIFs and transparent sticker variants. Counts and results can change. Android framework tests used the captured GIF and WebP files to check animation, scrolling visibility and long-press preview. Specific third-party chat clients can still choose whether to accept or display a file.
