# Discord emoji in Jora 1.4

Open **Jora → Personal → Discord emoji**. Enter your Discord account token, or tap the paste icon. Select **Connect & sync**. The status card shows the number of custom emoji and how many servers contain them. It also reports access errors and incomplete refreshes.

In a Discord message field, open Emoji and tap the Discord icon just to the right of Stickers. In other apps that spot still shows `:-)`. Jora uses the package name Android sends with the current editor. It does not need app usage access, accessibility access or an overlay permission.

![Discord picker showing two sample servers and recent emoji](previews/discord.png)

The example uses test servers, sample thumbnails and the public PepeTrophy image.

## Browse and insert

- Scroll through the grid, or tap a server name to jump to its section. Only servers with custom emoji get a section. The clock and the selected Discord icon both return to the top.
- Search on the device by server name, emoji name, `:name:`, ID or Discord emoji markup. Hold a tile to see its name.
- Tap a tile to insert the CDN URL at the cursor or replace a selection. Consecutive links get a separating space. Sending remains a separate action in Discord.
- **Recently used** holds the last 36 distinct picks accepted by the editor. It reflects taps in Jora. You can clear the list from the companion app.
- Tap the refresh button to request a new sync. Hold it to open Discord settings. Use **Replace token** to switch accounts. **Disconnect** removes the saved credential, catalogue, thumbnails and recents.

For example, `<a:PepeTrophy:940712966213496842>` inserts `https://cdn.discordapp.com/emojis/940712966213496842.webp?size=48&animated=true`. A static emoji uses `.webp?size=48` without the animation flag. Android 8 uses GIF previews for animated tiles and inserts the same WebP links as newer versions.

## Sync and storage

The initial connection starts a background sync. Starting Jora in a normal `com.discord` text editor, opening the panel or opening its settings checks whether a refresh is due. A successful pass stays fresh for 12 hours. There is no periodic job. Protected fields and private typing turn off browsing and automatic editor-triggered requests.

`DiscordApi` reads the [current account’s server list](https://docs.discord.com/developers/resources/user#get-current-user-guilds) and each [server’s emoji](https://docs.discord.com/developers/resources/emoji#list-guild-emojis). It uses HTTPS GET requests and follows pagination. Only the Discord API receives the Authorization header. Image downloads from `cdn.discordapp.com` use separate requests without credentials. The client does not send editor text, searches or messages to these endpoints.

`DiscordLibrary` shares a single refresh between the keyboard and settings. Cached emoji remain usable while the client checks for changes. A failed server keeps its last good list, a successful empty response clears that group, and a complete membership list removes servers the account has left. Partial failures normally retry on the next visit after 15 minutes. A [rate limit](https://docs.discord.com/developers/topics/rate-limits) pauses the pass until the server allows it to resume. A rejected credential stops automatic retries until you replace it or request a manual check.

The masked field accepts the supplied value directly and also recognises explicit `Bot ` and `Bearer ` prefixes. Discord [documents those two authentication schemes](https://docs.discord.com/developers/reference#authentication). A raw account token may be rejected. The status card shows what Discord returned. Only emoji accessible to the supplied credential can appear.

`DiscordVault` encrypts the token with AES-GCM and a key generated in Android Keystore. The app stores the encrypted value in private preferences and the catalogue under the no-backup directory. The thumbnail cache uses a 24 MiB target. Visible tiles load first and duplicate tiles share downloaded bytes. Each tile controls its own animation.

## Verification

Run the app module’s `DiscordTest`, `EditorTest` and `InsetTest` from Android Studio. Tests use synthetic credentials and simulated responses. Optionally set `JORA_DISCORD_SAMPLE` to a local copy of the animated PepeTrophy WebP to test decoding against the public example. Neither test credentials nor the sample image are packaged with the app.

The Discord glyph is adapted from [Simple Icons v15](https://github.com/simple-icons/simple-icons/blob/15.0.0/icons/discord.svg).
