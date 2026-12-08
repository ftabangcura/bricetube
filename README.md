# VOD Player for Android TV

A native Android TV app (Kotlin, Media3 ExoPlayer) that browses and plays the content of a
self-hosted m3u video player server. It shows up in the Android TV launcher, is driven entirely by
the remote, and plays what ExoPlayer plays (H.264, HEVC and MKV on boxes whose hardware supports
them), including live channels.

The app is only a client. It needs a server that offers the API described under
[Server API](#server-api); no server address is built in. A ready-made server is the
[videoplayer](https://github.com/ftabangcura/videoplayer) project, which runs with Docker Compose or Docker
Swarm (see its `SETUP.md`).

## Getting started

1. **Set up the server** (see the link above). It must be reachable from the TV: with the Docker Compose setup,
   set `BIND_ADDRESS=0.0.0.0` in its `.env` (section 3 of its `SETUP.md`). Note the server computer's address on
   your network, for example `http://192.168.1.20:8080`.
2. **Install this app on the TV** ([Install](#install) below).
3. **Open the app** and enter the server address, the user name (`admin` unless you changed it) and the
   password (the contents of the server's `secrets/videoplayer_password.txt`).
   To skip the typing on the TV, [set it up from adb](#set-it-up-from-adb-no-typing-on-the-tv) instead.
4. **Upload your m3u playlist** on the server's web page (**Update playlist**). It then shows up in the app.

## Install

What you need first:

- **`adb`** (Android platform-tools) on the computer you install from. Windows and macOS: download the
  platform-tools from [developer.android.com/tools/releases/platform-tools](https://developer.android.com/tools/releases/platform-tools).
  macOS with Homebrew: `brew install --cask android-platform-tools`. Debian and Ubuntu: `sudo apt install adb`.
  Check it with `adb version`.
- The TV and that computer on the **same network**.
- Someone at the TV with the remote: it shows an "Allow USB debugging?" prompt you must accept, and you type the
  server details into the app with the remote.

Steps:

1. On the Android TV box: Settings > Device Preferences > About, press OK on **Build** seven times to enable developer mode.
2. Settings > Device Preferences > Developer options: turn on **USB debugging** (the network debugging switch on some versions).
3. Note the box's IP address (Settings > Network).
4. Get the APK from the [Releases page](https://github.com/ftabangcura/bricetube/releases). The file is named
   `VODPlayer-<version>.apk`, for example `VODPlayer-1.2.1.apk`. From a terminal:

   ```bash
   gh release download --repo ftabangcura/bricetube --pattern 'VODPlayer-*.apk'
   ```

5. From a computer on the same network:

```bash
adb connect <box-ip>:5555                  # accept the prompt on the TV
adb install -r VODPlayer-<version>.apk     # -r keeps settings when upgrading
```

If you built the app yourself (see [Building](#building)), the file is
`app/build/outputs/apk/release/app-release.apk`.

Alternative without adb: copy the APK to a USB stick, or host it on your LAN, and open it
with a file manager app on the box (allow "Install unknown apps" for that app).

Then open **VOD Player** from the apps row.

## First start

The first time you open the app there is no server address yet, so the settings panel opens by itself. Everything
is typed on the TV with the remote (OK on a field opens the on-screen keyboard); a USB keyboard plugged into the
box also works if the keyboard is easier for you. The panel opens whenever the app cannot sign in. Enter the server address
(for example `https://vod.example.com`), the username and the password, and choose **Save and sign in**.
The details are stored in the app's private storage on the box. **Settings** at the bottom of the
player list changes them later.

Controls: OK selects, Back goes up one screen, OK on the search box opens the on-screen keyboard
(or use the voice button on the remote). During playback, any arrow key shows the controls.
Watch position and "Watched" marks are kept on the box, per player and title.

### Switching channels without stopping

While something plays, you can pick another video or channel without going back to the list:

| Key | What it does |
|---|---|
| Up or Down (controls hidden) | Opens the channel panel on the right; the picture keeps playing |
| OK on an entry | Switches to it and closes the panel |
| Back | Closes the panel (a second Back leaves the player) |
| Channel Up / Down, Page Up / Down | Steps to the previous / next entry without opening the panel |
| Menu or Guide | Opens the panel, on remotes that have those keys |

The panel lists the same search and category you came from, and has its own search box. When you
switch to a live channel, the old picture stays up until the new channel is ready. If it fails to start,
you keep watching the old one and see a short message. Left, Right and OK show the playback controls;
Up and Down only open the panel while those controls are hidden.

**Mi Box remote.** The remote that ships with the Mi Box (it identifies itself as "Xiaomi RC") has 13 buttons
besides Power. This is what each one sends, captured with `adb shell getevent -l` on a Mi Box 4:

| Button | Android key | Used by this app |
|---|---|---|
| Up, Down, Left, Right | `DPAD_UP`, `DPAD_DOWN`, `DPAD_LEFT`, `DPAD_RIGHT` | Menus and controls; Up/Down open the channel panel when the controls are hidden |
| OK | `DPAD_CENTER` | Select |
| Back | `BACK` | Go back, or close the panel |
| Home (circle) | `HOME` | Handled by the system |
| All apps (grid of dots) | `ALL_APPS` | Handled by the system |
| Assistant (microphone) | `ASSIST` | Handled by the system |
| Volume + / - | `VOLUME_UP` / `VOLUME_DOWN` | Handled by the system |
| Netflix | `NETFLIX` | Handled by the system |
| Prime Video | `BUTTON_2` | Not usable: the box intercepts it and launches Prime Video, so no app receives it |

None of the 13 buttons sends Channel, Menu, Guide or Page Up/Down, so those keys in the table above only
matter with a different remote, such as a universal remote or your TV's remote over HDMI-CEC.
(The box's key layout for this remote does define `MENU`, but no button on it sent that key.)

The Prime Video button was tested as a shortcut for the panel, but the system starts Prime Video itself
(confirmed in logcat), so the app never sees the key. Up and Down are the way to open the panel on this remote.

## Set it up from adb (no typing on the TV)

The app can take its server address, user name and password from the command that starts it, so nothing has to
be typed with the remote. Run this from the computer you installed from:

```bash
adb shell "am start -S -n org.bricetube.app/org.bricetube.app.MainActivity --es server 'http://192.168.1.20:8080' --es user 'admin' --es password 'YOUR-PASSWORD'"
```

The app opens, signs in and shows the players. The settings are saved on the box, so this is a one-time step.
`-S` restarts the app if it is already open. Version 1.2.0 ignored the command while the app was open, so use `-S`
there; from 1.2.1 on the app also takes the new settings while it is open.

- `server` may be written without `http://`; it is then taken as `http://`. A user name and password are optional
  (leave them out for a server without login). Any of the three can be given alone to change just that setting,
  except that giving a different server without a password clears the saved user name and password, so saved
  credentials are never sent to another server.
- The password is visible on the command line: in your shell history, and briefly in the TV's process list. Use
  this on a network you trust, clear the history afterwards if it matters, or type the password on the TV instead.
- The command is written for bash or zsh. A password containing a single quote (`'`), or another shell, needs
  different quoting.
- Anything that can send an intent to the app on the box can do the same, so keep the TV off networks and apps you
  do not trust. Sending the command again with new values simply replaces the settings.

## Building

The Android SDK (platform 34, build-tools 34) and JDK 17 are required.

```bash
echo "sdk.dir=$HOME/path/to/android-sdk" > local.properties
./gradlew assembleRelease
# result: app/build/outputs/apk/release/app-release.apk
```

The release build is signed with the local debug key, which is fine for sideloading. To use your own key,
create `keystore.properties` (git-ignored) with `storeFile`, `storePassword`, `keyAlias` and `keyPassword`.
Updates must be signed with the same key as the installed app.

## Server API

The app talks to these endpoints. `<player>` is the path of a player (the main one is at the root).

| Request | Purpose |
|---|---|
| `POST /login` (form: `username`, `password`) | Signs in; answers `303` and sets a `session` cookie. A redirect to `/login?error=...` means it failed |
| `GET /api/players` | Lists the players: `[{ "label", "path", "videos" }]` |
| `GET <player>/api/videos?q=&group=&offset=&limit=` | Search; answers `{ "total", "items": [{ "id", "title", "group", "live" }] }` |
| `GET <player>/api/groups` | Categories: `[{ "name", "count" }]` |
| `GET <player>/stream/<id>` | A movie or episode, with HTTP range support |
| `POST <player>/api/watch?id=<id>&v=<viewer>` | Starts a live channel; answers `{ "playlist": "/hls/..." }` (an HLS playlist) |
| `POST <player>/api/stop?v=<viewer>` | Releases the live channel for that viewer |

Requests without a valid session get `401`; the app then signs in again with the saved login and retries.

## Notes

- Keep the server reachable only from a network you trust. The app accepts `http://` addresses
  (for example `http://192.168.1.10:8080`) as well as `https://`, but then the password travels unencrypted.
- The session cookie is only ever sent to the configured server.
- A live channel is released on the server when you leave the player.
- Not done yet: automatic next episode, and uploading playlists.
