# NovaTV

[Back to the launcher guide](../docs/launcher.md#novatv)

A tvOS-inspired home screen for Android TV, built next to the reference launcher in [`launcher/app`](../launcher/app) and
installed as a **separate app** (`io.github.badr375.novatv`). It never replaces `com.gathin.tvhome` or the TV's own
launcher: open it from the TV's app row, and press Back to return to Google TV.

Designed for the Xiaomi MiTV-MOSR4 (MediaTek MT5867, Android TV 11, 1.4 GB RAM, 1280 x 720 UI at 213 dpi), and
written to run on any Android TV 8.0 (API 26) or newer.

## What it does

- **Top Row and app grid.** Every TV app, found automatically and kept up to date when apps are installed or
  removed. The Top Row is a frosted-glass tray of favourites; the first start pins YouTube, Netflix, Prime Video,
  Disney+ and Live TV when they are installed.
- **Large rectangular tiles.** An app's own TV banner fills its tile. An app without one gets a tile in its icon's
  colour, with its name.
- **tvOS focus.** The focused tile grows, lifts on a soft shadow and catches a glass highlight; its name appears under
  it. Moving into the grid slides the Top Row up under the clock, as on tvOS.
- **Clock and date** in the top-right corner, with two round glass buttons: **Inputs** and **Control Center**.
- **Control Center.** Inputs (HDMI with connection state, Live TV), Network, Bluetooth, Picture, Sound, TV Settings,
  the Google TV home screen, Manage apps and NovaTV Settings. A shortcut this TV does not offer is dimmed and says so
  when pressed.
- **Organise apps.** Hold OK on a tile (or press Menu) for Open, Move, Add to / Remove from Top Row, Hide from Home and
  App info. In Move, the tile jiggles; the arrows move it (Up from the first grid row puts it in the Top Row), OK drops
  it and Back cancels.
- **Wallpapers.** Six gradient scenes rendered in code (Aurora, Dusk, Ocean, Graphite, Meadow, Ember), or your own
  photos: **Add photo** where the TV has a picker, or copy JPEG/PNG files to
  `Android/data/io.github.badr375.novatv/files/wallpapers/` (for example with `adb push`).
- **NovaTV Settings.** Wallpaper, 5 or 6 tiles per row, 12/24-hour clock, show hidden apps, reset layout, and the
  opt-in Home entry below.

## Remote

| Button | On the home screen |
| --- | --- |
| Arrows | Move the focus. Rows never wrap; Up and Down keep the column. |
| OK | Open the app or button. |
| Hold OK (or Menu) | Tile options. |
| Back | Grid → Top Row → back to Google TV. Closes panels and cancels Move. |
| Home, Input, Settings, YouTube, Netflix, Prime Video | Untouched: the TV handles them as before. |

## Safety

- Nothing is disabled, uninstalled or replaced, and NovaTV runs no script on the TV.
- One permission, `ACCESS_NETWORK_STATE` (normal, granted at install), for the Network tile. No `INTERNET`, no
  location, no accessibility service, no background service: NovaTV only does work while it is on screen.
- **Home is opt-in.** The manifest's HOME entry (`.HomeAlias`) is disabled at install, so NovaTV cannot become the
  default launcher by itself. "Offer NovaTV as a Home app" in NovaTV Settings switches only that entry on or off;
  which Home app the TV uses stays the TV's and your choice. Google TV stays one press away in Control Center.

## How it stays light

- Plain framework views, no dependencies, no WebView: the release APK is a few hundred KB.
- **Simulated Liquid Glass without real-time blur.** The wallpaper is blurred once, at about 80 x 45 pixels, when it
  changes; every glass surface draws the part of that tiny image behind it, scaled up, plus a tint and a bright rim.
  That is one textured rounded rectangle per surface.
- Focus and scrolling animate RenderNode properties only (scale, elevation, translation). The only animation that
  runs continuously is the jiggle of a tile being moved.
- Tile artwork is drawn once per app at tile size on a background thread; the gradient wallpapers are rendered at half
  the screen size; photos are decoded at screen size.
- The clock follows `ACTION_TIME_TICK` while NovaTV is visible; nothing polls.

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

Built on CleanYourTV (MIT licence). Typeface: [Outfit](../launcher/FONT-LICENSE-OFL.txt) (SIL Open Font License 1.1),
the same file the reference launcher ships.
