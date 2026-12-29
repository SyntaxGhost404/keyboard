# The expression picker in Jora

Hold the comma or open Emoji from the four-square menu. Drag vertically through the whole emoji list. A short drag moves the list under your finger, a flick keeps moving after release, and a category icon jumps to a section. Holding a supported emoji opens its variants. You can slide onto one or lift and tap.

The footer switches between typing, emoji, GIFs, stickers and text emoticons. In the Android Discord app, the [Discord emoji tab](discord.md) replaces text emoticons. Tap the active tab to return to the top. Hold backspace to delete repeatedly. The emoji search works with English and বাংলা. Text faces have their own recent list and 14 groups.

The media tabs show recent items first when you have used them. The clock opens the full recent list. Hold the clock for favourites. Hold a card to preview, save or insert a link. Recent and favourite items can load from the device while new results arrive from Tenor. [How Tenor works](tenor.md) covers the network, model, storage and editor handoff.

## Measurements and reference files

The reference was the full Gboard 18.8.4 ARM64 APK in this repository. Resource names below identify this particular build. The measurements from the phone screenshots are distinct from values read out of the APK.

| Evidence | Jora implementation |
| --- | --- |
| The 576 × 1280 reference has approximately 620 px between the panel top and the three-button bar. The older Jora panel used the English height of 408 px. | `ExpressionPanel.preferredHeight` targets 388 dp on a 360 dp wide phone. It scales with safe width, caps the result for shorter windows and uses a separate landscape limit. |
| `res/IH_.xml` specifies `layout_customizedKeyboardHeight` through theme attribute `0x7f0400c1`. The APK has multiple size profiles. | `Board.onMeasure` measures the panel before it consults the language, number row, strip, one-hand mode, split layout or typing scale. `ImeFrame` reserves system insets once. Returning to typing reuses all the user's settings. |
| `FixedHeightNavigationRow` uses a themed height and a minimum based on `0x7f0700f2` and `0x7f0700f3`. The key is 38 dp with two 5 dp margins. | A 48 dp footer stays outside the scrolling area. Each middle tab has a 52 × 38 dp cap at the reference width. |
| `EmojiPickerBodyRecyclerView` and `EmojiPickerLayoutManager` provide a scrolling grid. The picker builder `jew` uses a nine-column reference with 45 dp rows and 30 dp symbols. `res/2dr.xml` defines the category marker. | `EmojiPanel` recycles native Android rows in a continuous list, tracks the visible category and uses the 28 × 2 dp indicator. Android's installed emoji fonts determine which glyphs are available. |
| The reference GIF gallery has an 8 dp gap between two columns. The sticker gallery has a 4 dp gap between four square tiles. Both start 12 dp inside the edge. | `TenorPanel` fills the shorter GIF column first, keeps transparent stickers on white tiles and pauses off-screen animations. The search pill and clock stay fixed. The collection titles describe Jora's own history, favourites and Tenor results. |

`tools/prepare_picker.py` verifies the full APK digest before reading its binary XML. It extracts the ten category vectors from the order of array `0x7f030026` and the `:-)` footer vector from `res/PYw1.xml`. It follows the group references from `res/iow.xml` and resolves string resources, including escaped backslashes, to produce 14 × 32 text faces. The resulting files are included in the project. Regeneration requires Python, androguard 4 and Android's `aapt2`.

## Checking the change

`BrowseTest` checks sizing across typing preferences, live drag motion, fling, category jumps, button visibility, variant selection, emoji search, private input, backspace and text faces. `InsetTest` checks the input hierarchy on Android 10, 11 and 15. `MediaTest` checks the card geometry, network failures, fixed controls, animation visibility, recent items, favourites, content types and read grants. Run the unit tests for the app module in Android Studio. The default tests use generated images. The capture-based visual test requires local Tenor samples.
