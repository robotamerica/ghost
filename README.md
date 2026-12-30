# ghost rack

A retro-modular Android home launcher. The native shell is a small Java WebView. The whole interface is one local HTML file.
No frameworks, no analytics, no Android Studio. GitHub Actions builds the APK.

```
app/src/main/
  AndroidManifest.xml              HOME activity + notification listener
  java/ca/robotameri/ghost/
    MainActivity.java              WebView shell, back/home/resume events, media picker
    Bridge.java                    window.ghost: apps, launch, stats, notifs, media, torch, volume
    DeskActivity.java              desktop-mode screen (assets/www/desk.html)
    GhostListener.java             notification listener (signals + media deck)
  assets/www/index.html            the whole rack
.github/workflows/build.yml        builds + publishes a "nightly" release
```

## 1. push the repo (macOS)

```zsh
cd ~/dev && unzip ~/Downloads/ghost.zip && cd ghost
git init -b main && git add . && git commit -m "ghost rack v0.2"
gh repo create robotamerica/ghost --private --source=. --push
```

## 2. stable signing key (once)

Do this before the first install. Without it, every build gets a new key, so updates fail and reinstalling wipes your rack.

```zsh
keytool -genkeypair -v -keystore debug.keystore -storepass android -alias androiddebugkey \
  -keypass android -keyalg RSA -validity 10000 -dname "CN=ghost,O=km.nada,C=MX"
base64 -i debug.keystore | gh secret set DEBUG_KEYSTORE_B64 -R robotamerica/ghost
rm debug.keystore
gh workflow run build -R robotamerica/ghost
```

## 3. install on the phone (Termux)

```zsh
gh release download nightly -R robotamerica/ghost -p ghost.apk -D ~/storage/downloads --clobber
termux-open ~/storage/downloads/ghost.apk
```

Then:

- Settings → Apps → Default apps → Home app → **ghost**
- In the rack, tap **patch access** on SIGNALS or DECK, then turn on **ghost signals**. This lights up notifications and media control.

On Android 13 and newer, sideloaded apps may need "Allow restricted settings" before notification access can be enabled. Find it in App info → ⋮.

## 4. modules

| module | does | tap | long-press |
|---|---|---|---|
| chrono | rolling digits, seconds bar, next alarm, weather | focus timer · cycle weather | clock app · refresh weather |
| telemetry | mem / sto / bat / tmp VU meters, net, uptime | matching settings page | |
| switchboard | torch, wifi panel, bt, vol −/+, sound panel | toggle | |
| deck | now playing, marquee, spectrum, transport | prev · play/pause · next | |
| signals | last five notifications | open | dismiss · `clr` clears all |
| vision | dithered generative city, or your image or video | glitch | load media (`load` button too) |
| focus | now line + todo list | edit · tick | delete |
| often | most-launched apps | launch | app menu |
| patchbay | rebindable jacks (`pkg:` `url:` `settings:` or builtins) | run | repatch · `+` adds |
| log | timestamped lines (off by default) | | |

Long-press any module header to enter **rack edit**: ◂ ▸ to move, `1u/2u` to resize, ⏻ to unpatch.
The **rack** key holds themes (wada310, onedark, phosphor), matrix rain, scanlines, module order and size, resets, and Android shortcuts.

## 5. terminal

The **terminal** key opens tty0. Type an app name to fuzzy-find it, then press enter to launch. `?query` searches the web.

`help ls open info rm hide web ai apps rack edit theme matrix scan focus now todo log torch vol notif neofetch date whoami clear exit`

The key row gives you `tab` (complete), `↑ ↓` (history), and quick commands.

## 6. gestures

- swipe up on the dock → app drawer
- pull down at the top of the rack → notification shade
- drawer letter rail → drag to scrub
- long-press an app anywhere → open, info, patch, hide, uninstall
- back closes the topmost layer; home resets the rack

## tend it

Everything visual is in `index.html`. The parts you'll touch most:

- `CONFIG`: identity, weather coordinates, focus minutes, mantras, search and ask URLs
- `MODS`: each module is `{name, sizes, mount(body, api), tick?, slow?(stats), fast?}`. Add an entry, then add it to `DEFAULT_LAYOUT`.
- `[data-theme=…]` blocks: the plate, screen, LED, and cable colours

To preview in a desktop browser, open `index.html` directly. Mock apps, stats, notifications and media fill in when `window.ghost` is absent.

## ghost desk (Pixel desktop mode)

Plug the Pixel into a monitor with ghost on the phone screen and choose **Desktop**: ghost desk opens on the monitor. To reopen it, run `desk` or open **ghost desk** from the taskbar's app list.

| action | key |
|---|---|
| search apps | `/` or `ctrl space` |
| bay popup | `` ` `` or `ctrl ↓` |
| jot · now · focus 25 | `alt o` · `alt w` · `alt f` |
| text/paper · next theme | `alt g` · `alt t` |

Drag a module anywhere that is not a button. Resize from its right edge, bottom edge or corner. Right-click the wallpaper for the menu, a title bar to hide a module, a bay tile to remove it.

Settings: `alt p` (theme, paper, size, glass, modules). `ctrl +` and `ctrl -` scale the desk.

If Android allows it, ghost desk is the home screen of the external display. The settings panel says which you got.

Ghosty mode: `alt y`, or right-click → ghosty mode. It shows only the ghost, hides work apps from search and the bay, and leaves via right-click → leave ghosty mode. It follows the newest ghosty switch from the Mac or phone; switching on the desk stays on the desk.

Windows: right-click a bay tile for open, open left, open right, open full or remove. In search, `alt ←` `alt →` `alt ↑` opens the selected app in that position. Android may ignore the position for an app that is already open.

Staying cool: animations pause and refreshes slow down when the desk is not the front window or the phone reports moderate heat. `alt p` → `still` turns motion off for good.

Spaces: five, `alt 1`–`alt 5` or `alt [` `alt ]`. Each keeps its own widgets, layout and bay. Spaces do not move app windows; for that use Android's own desktops (add one from the overview, switch with `super ctrl [` / `]`).

Keys (left alt): `alt space` search, `alt d` dock, `ctrl alt 1`–`9` bay app, `alt enter` Termux, `alt h` show desk, `alt o` jot, `alt shift o` Zettelmind, `alt w` now, `alt f` focus, `alt g` text/paper, `alt t` theme, `alt y` ghosty, `alt p` patchbay, `alt /` list.

To use them inside other apps: `alt p` → set up keys, then turn on **ghost hotkeys** in Accessibility. If it is greyed out: Settings → Apps → ghost → ⋮ → Allow restricted settings.

Apps opened from the desk belong to the space you opened them on: switching spaces brings the desk forward, then that space's apps. `alt q` forgets them. Apps opened from Android's taskbar are not tracked.

`alt s` opens Slack's web app in Firefox. Turn on Firefox's `Desktop site` for it once. Install Tampermonkey in Firefox to run the Nyoom theme.

The desk runs full screen over Pixel's desktop. It cannot replace it as the system home.

### ghost's own screen (no Pixel desktop)

A small helper runs as the Android shell, makes a second screen with no system decorations, and ghost shows it on the monitor. Mouse and keyboard are forwarded into it.

Start it once after every phone reboot or ghost update, with USB debugging on and the phone plugged into the Mac:

    ./ghost-stage.sh

Then plug into the monitor. `./ghost-stage.sh stop` ends it, `./ghost-stage.sh log` shows what went wrong. On the monitor, ctrl+alt+backspace returns to the plain desk.

Search for "slack desktop", "gmail desktop" or "docs desktop" to open those sites in Firefox. Turn on Firefox's Settings, Site settings, "Always request desktop site" once.

Open apps are listed in the top bar. Click a name to bring its window forward, click × (or alt+q) to close it.
