# NovaTV

[Back to the launcher guide](../docs/launcher.md#novatv)

A tvOS-style home screen for Android TV, built next to the reference launcher in [`launcher/app`](../launcher/app) and
installed as a **separate app** (`io.github.badr375.novatv`). It never replaces `com.gathin.tvhome` or the TV's own
launcher: open it from the TV's app row, and press Back to return to Google TV.

Designed for the Xiaomi MiTV-MOSR4 (MediaTek MT5867, Android TV 11, 1.4 GB RAM, 1280 x 720 UI at 213 dpi), and
written to run on any Android TV 8.0 (API 26) or newer.

## What it does

0.3.0 recreates the tvOS Home Screen from the approved reference designs (1280 x 720, every size in design pixels,
1:1 on the MiTV-MOSR4). What it looks like and why is in [DESIGN.md](DESIGN.md).

- **Cinematic Top Shelf.** The focused Top Row app's artwork fills the screen, with its title in a condensed display
  face at the top left and "Press up for full screen" above the Top Row. Up shows it full screen; Down comes back.
  Each app's artwork, in this order: what you chose for it (an image you import, a Movie Database backdrop, a
  scene or its App Banner); with the Movie Database on, a backdrop of a popular title the app streams in your region
  (Netflix, Prime Video, Disney+ and others), a different one each day; otherwise one of 15 scenery photographs, a
  different one for each app and each day, with the app's logo (its icon and name) at the top left. Switching apps
  cross-fades the artwork and its text.
- **Top Row and grid.** Real installed TV banners on 167 x 100 tiles in a frosted tray (31, 526, 1218 x 148). The
  focused tile grows 1.19x on a deep shadow with a sheen. Down into the grid: everything moves up 486 px, the Top
  Shelf blurs and dims behind the apps, and the focused app's name appears under it.
- **Status capsule and Control Center.** Time and a Control Center button at the top right. Control Center: Inputs
  (HDMI with connection state, Live TV), Wi-Fi, Bluetooth, Sound (where it plays) and Picture (its resolution), then
  Search, Accessibility, Screen Saver and NovaTV Settings. Each opens the TV's own screen for it.
- **Context menu.** Hold OK (or press Menu) on a tile: Top Shelf Artwork, Move, Hide from Home, App Info, Add to or
  Remove from Top Row, Tile Artwork.
- **Library.** Left from the first Top Row app: Search, Home, Apps, Inputs, Settings and your Top Row apps, with each
  app's Top Shelf. NovaTV shows only installed apps and their own artwork; it has no viewing history and invents none.
- **Top Shelf Artwork** (from a tile's menu): choose the image, App Banner or nothing; title, title style (Text or
  Hidden), focus point (Left, Center, Right) and dimming per app. Every image stays on the TV and works offline.
- **Import Artwork:** from a USB drive, the TV's storage or the system file picker, or **from your phone** (below).
- **The Movie Database** (optional, off by default): search movies and TV shows and pick a backdrop, saved at the
  highest resolution available (kept up to 3840 x 2160) with its title.
- **Wallpapers** (eight scenes or your photos), light and dark, and every 0.2.0 setting, carried over.

### Phone Upload

In Import Artwork, choose **From Phone** and **Turn On Phone Upload**. The TV shows a QR code, its address (for
example `http://192.168.1.50:8080`) and a 6-digit pairing code. Scan the code with the phone's camera (the pairing
code is filled in for you) or type the address and the code, choose photos, and choose **Allow** on the TV.

- Off until you turn it on; it stops by itself after the transfer, after 10 minutes, after 5 wrong codes, or when the
  Import screen closes or NovaTV goes to the background.
- Only on your home network: the server binds the TV's private address only, and checks the Host and Origin of every
  request. One phone at a time, with a 128-bit session token, and nothing is received until you choose Allow.
- At most 20 images, 40 MB each and 300 MB in all; JPEG, PNG or WebP only. Every image is decoded and written again
  as a new JPEG (at most 3840 x 2160), which also drops location and camera data.
- The page is served by the TV itself under a strict Content Security Policy; nothing passes through the internet.

### Why not the apps' own artwork?

Android TV gives a third-party launcher no supported way to read another app's content. The TV Provider, where
Netflix or YouTube publish their Home Screen rows, lets each app see only its own channels and programs; only
system apps can read all of it. Now-playing artwork (media sessions) needs a special access grant TVs do not offer,
and covers only what is playing. So NovaTV does not read or scrape other apps. Instead, with the Movie Database on,
it asks TMDB which titles each streaming service offers in your region (availability data from JustWatch) and shows
one of their backdrops. Apps that are not streaming services, and every app while the Movie Database is off, get
scenery.

### The Movie Database (TMDB)

1. Create a free account at themoviedb.org, then an API Read Access Token (or v3 API key) in its API settings.
2. On the TV: Settings › Top Shelf › Movie Database. Turn it **On** and add the token. Typing it with the remote is
   slow; the Google TV app on your phone can type or paste it into the TV's text field.
3. In a tile's Top Shelf Artwork, choose **Movie Database** or **Search Movies**.
4. **Top Shelf from Streaming Apps** (on by default once the Movie Database is on) fills each streaming app's Top
   Shelf by itself. It asks only when that app is focused on the Home Screen: at most two small requests per app a
   day, the list of services once a week, and one image of about 200 KB per app a day, cached on the TV (at most 24
   images). Turn it off on the same page.

The token is stored only on the TV, encrypted with a key held in the Android Keystore; it is never shown in full,
never logged and never backed up (backups are off for NovaTV). NovaTV connects to TMDB only while you search or
download, over HTTPS. Downloaded backdrops stay on the TV for offline use; Settings shows their number and size and
can clear them. This product uses the TMDB API but is not endorsed or certified by TMDB. Streaming availability data:
JustWatch.

## Settings

NovaTV Settings (the round Settings button in Control Center) is a full screen with its pages in a glass sidebar.
Rows show their value; OK changes it; numbers also move with Left and Right. Back returns to the sidebar, then closes.

| Page | Settings |
| --- | --- |
| Appearance | Automatic, Dark, Light; Restore Default Appearance |
| Wallpaper | Eight scenes, your photos, Import Images, Add Photo |
| Home Screen | Columns (4 to 7), Tile Size, Spacing, Corner Radius, Tile Shape (5:3 or 16:9), App Names, Top Row Style |
| Top Shelf | Artwork (Per App, Wallpaper, App Banner), When an App Has No Artwork (Scenery, App Banner, Wallpaper), Titles, Motion (Slow Pan or Still), Dimming, Movie Database, Imported Artwork, Reset All Top Shelf Artwork |
| Glass | Liquid Glass (Regular or Clear), Rendering (Automatic, Full, Optimized), Performance (measured frame times and memory), Transparency, Blur, Edge Highlights |
| Motion | Animation Speed, Focus Zoom, Light Sweep, Shadows, Reduce Motion |
| Clock | Show, Position, 12/24-hour, Weight |
| Apps | Show Hidden Apps, Reset App Layout |
| Home App | Offer NovaTV as Home App (off by default); Return to NovaTV (off by default), with Open at Power On and Home Button (Standard or Instant) once it is on; TV Settings, Google TV, Manage Apps; version |

Updating from 0.2.0 keeps every setting, the app order, the Top Row and hidden apps (same app id and signing key).
The new defaults (6 columns, 5:3 tiles) apply only to settings you never changed. 0.2.0's "Top Shelf off" becomes
Artwork: Wallpaper.

## Remote

| Button | On the home screen |
| --- | --- |
| Arrows | Move the focus. Up from the Top Row: Top Shelf full screen; Up again: Control Center. Left from the first Top Row app: Library. |
| OK | Open the app or button. |
| Hold OK (or Menu) | Tile options. |
| Back | Full screen or grid → Top Row → back to Google TV. Closes panels and screens and cancels Move. |
| Home | Untouched, unless Return to NovaTV is on (below): then it brings back NovaTV. |
| Input, Settings, YouTube, Netflix, Prime Video | Untouched: the TV handles them as before. |

## NovaTV as the Home screen

Some TVs keep Google TV as Home whichever app is chosen. On the Xiaomi MiTV-MOSR4 (upstream cleanyourtv
[#49](https://github.com/Gathin23/cleanyourtv/issues/49)) `cmd package set-home-activity` and the HOME role both
report success, yet Home still opens Google TV: it outranks every other Home app, and the next one in line is
Setup's recovery screen. The fix in that issue disabled Google TV and setupwraith. NovaTV does not do that. Its
optional helper, **Return to NovaTV**, leaves both installed, enabled and Android's Home:

- When Google TV's home screen comes to the front (Home, Back out of an app, power-on), NovaTV opens in its place.
  NovaTV is started like an app, so Google TV stays the home process and the remote's YouTube and Netflix buttons,
  which go through it, keep working (upstream #1274). Setup and recovery screens are never covered.
- **Open at Power On** (on by default): NovaTV opens when the TV is turned on or wakes from standby. A Live TV input
  that the TV resumes in the first four seconds is sent back once.
- **Home Button: Standard** (default) learns only which app comes to the front. Google TV may show for a moment
  before NovaTV. **Instant** also catches the Home key, so Google TV does not show at all, but on this model a key
  helper stops a held volume key from repeating: one step per press (upstream #944).
- Google TV opened from NovaTV Settings stays on screen until you open an app or turn off the TV. In Standard
  mode, pressing Home there leaves you in Google TV. Open NovaTV from the app row, or use Instant.

Turn it on: NovaTV Settings › Home App › Return to NovaTV opens the TV's Accessibility settings; under Services,
choose **NovaTV Home Button**. If the TV shows no Services list, over ADB:

```sh
adb shell settings get secure enabled_accessibility_services
# empty or null:
adb shell settings put secure enabled_accessibility_services io.github.badr375.novatv/.HomeHelper
# otherwise, keep what was there and add NovaTV after a colon:
adb shell settings put secure enabled_accessibility_services '<what it printed>:io.github.badr375.novatv/.HomeHelper'
adb shell settings put secure accessibility_enabled 1
```

Turn it off: Return to NovaTV › Turn Off, or the TV's Accessibility settings, or write back the list printed
before. Nothing else changes, so turning it off is all there is to undo.

Cost: the helper runs in its own process (`io.github.badr375.novatv:home`) with no images, so the main NovaTV
process and its artwork can be reclaimed while another app plays. It is told about window changes only (a few per
button press; apps send nothing else), reads no screen content, keeps no timers and makes no connections.

### Check on the TV

None of this has run on a MiTV-MOSR4 yet. After turning it on:

1. `adb shell dumpsys accessibility | grep -i novatv`: the service is bound, `capabilities=8` is fine; in
   Standard there must be no `FLAG_REQUEST_FILTER_KEY_EVENTS`.
2. Press Home from Netflix, YouTube and an HDMI input; then `adb shell dumpsys activity activities | grep
   mFocusedApp` shows `io.github.badr375.novatv/.NovaActivity`.
3. Hold Volume Up: in Standard it ramps as before.
4. Standby with the remote, wait a minute, wake: NovaTV is in front. Then pull the plug for a cold start.
5. The YouTube, Netflix, Prime Video, Input and mic buttons still work; Back at NovaTV's Top Row stays in NovaTV.
6. `adb shell dumpsys meminfo io.github.badr375.novatv:home` for the helper's own memory.

If anything misbehaves, turn the helper off and Home is Google TV again.

## Safety and privacy

- Nothing is disabled, uninstalled or replaced, and NovaTV runs no script on the TV. No root, no firmware changes.
- Permissions: `ACCESS_NETWORK_STATE` (Control Center), `INTERNET` (only for The Movie Database and Phone Upload,
  both off by default), `READ_EXTERNAL_STORAGE` / `READ_MEDIA_IMAGES` (asked only when you open USB Drive or TV
  Storage in Import Artwork) and `BLUETOOTH` up to Android 11 (whether Bluetooth is on). No location. No background service unless you
  turn on Return to NovaTV, an accessibility service that only learns which app comes to the front (see above);
  otherwise NovaTV only works while it is on screen.
- No tracking, analytics or advertisements, and no connection at all unless you use one of the two optional features.
  Outgoing connections are HTTPS only.
- **Home is opt-in.** The manifest's HOME entry (`.HomeAlias`) is disabled at install, so NovaTV cannot become the
  default launcher by itself. "Offer NovaTV as Home App" switches only that entry on or off.

## How it stays light

- Plain framework views, no dependencies, no WebView. The test build is about 2.5 MB, mostly the scenery.
- **Liquid Glass without real-time blur.** What is behind the glass (the Top Shelf image, the wallpaper or the open
  page) is softened once, at a quarter size. Each glass surface bends it through a precomputed lens mesh, strongest
  at the rim, re-toned to what is behind it, with a rim light that follows the focus. Optimized rendering drops the
  lens; Automatic does so by itself if frames run slow. See [DESIGN.md](DESIGN.md#032-liquid-glass).
- Scenery: 15 photographs at 1280 x 720 in WebP, 1.4 MB in all, decoded only when an app needs one.
- **The Top Shelf is rendered once per app** on a background thread into one screen-sized bitmap, with two tiny
  blurred copies (the glass frost and the grid backdrop). At most four are kept (about 15 MB). The Slow Pan runs only
  while the Top Row is focused and nothing covers it, and stops with Reduce Motion.
- Thumbnails decode at card size; Movie Database thumbnails are cached (12 MB in memory, 25 MB on disk).
- Focus, sway, light sweep and scrolling animate RenderNode properties; nothing animates at rest.

## Build and install

NovaTV is its own Gradle project in `nova/`, outside the launcher's build (which stays the launcher app alone). It
has no Gradle wrapper of its own and uses the launcher's. With JDK 17 and Android SDK platform 34 (see
[Build it yourself](../docs/launcher.md#build-it-yourself)), from the repository root:

```sh
launcher/gradlew -p nova testReleaseUnitTest lintRelease assembleRelease
adb connect <tv ip>
adb install -r nova/build/outputs/apk/release/novatv-release.apk
```

CI runs the same three tasks in [`.github/workflows/nova.yml`](../.github/workflows/nova.yml) on every change under
`nova/`, and uploads no APK.

Then open **NovaTV** from the TV's app row. To remove it: `adb uninstall io.github.badr375.novatv` (or uninstall it
in the TV's settings), which leaves the TV exactly as it was.

## Credits

Built on CleanYourTV (MIT licence). Typefaces: Inter 4 by Rasmus Andersson, SIL Open Font License 1.1
([licence](INTER-LICENSE-OFL.txt)), subset to Latin, Greek, Cyrillic and Vietnamese; Anton by the Anton Project
Authors, SIL Open Font License 1.1 ([licence](ANTON-LICENSE-OFL.txt)), subset to Latin. QR codes: QR
Code generator library by Project Nayuki, MIT licence (its notice is kept in
[`src/main/java/io/nayuki/qrcodegen`](src/main/java/io/nayuki/qrcodegen)). Movie data and images: The Movie Database
(TMDB); the TMDB logo is TMDB's, used for the attribution TMDB requires. This product uses the TMDB API but is not
endorsed or certified by TMDB; streaming availability data from JustWatch. Scenery photographs: public domain and
Unsplash Licence, from the Pop!_OS and elementary OS wallpaper collections; see [SCENERY-CREDITS.md](SCENERY-CREDITS.md).
The icons are original line drawings; no Apple artwork, fonts or symbols are used. The wallpapers and the icon
are generated by [`tools/make_wallpapers.py`](tools/make_wallpapers.py) and [`tools/make_icon.py`](tools/make_icon.py).
