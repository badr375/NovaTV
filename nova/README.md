# NovaTV

[Back to the launcher guide](../docs/launcher.md#novatv)

A tvOS-inspired home screen for Android TV, built next to the reference launcher in [`launcher/app`](../launcher/app) and
installed as a **separate app** (`io.github.badr375.novatv`). It never replaces `com.gathin.tvhome` or the TV's own
launcher: open it from the TV's app row, and press Back to return to Google TV.

Designed for the Xiaomi MiTV-MOSR4 (MediaTek MT5867, Android TV 11, 1.4 GB RAM, 1280 x 720 UI at 213 dpi), and
written to run on any Android TV 8.0 (API 26) or newer.

## What it does

0.2.0 is a visual redesign built on Apple's Human Interface Guidelines and Liquid Glass; the reasoning, tokens and
components are in [DESIGN.md](DESIGN.md).

- **Top Shelf, Top Row and app grid.** Every TV app, found automatically and kept up to date. The Top Row is a
  frosted-glass tray whose corners stay concentric with its tiles; focusing one of its apps washes the top of the screen
  with that app's colours (its artwork, flipped and blurred, as tvOS does) under its name.
- **Tiles and focus.** An app's TV banner fills its tile; an app without one gets a tile in the manner of a tvOS icon.
  No borders. The focused tile grows about 1.09x, lifts on a soft shadow, catches a sweep of light from the direction
  focus came from and sways gently into place; its name fades in below.
- **Clock, date and network** at the top, with round glass **Inputs** and **Control Center** buttons.
- **Control Center.** One glass panel that grows out of its button: Inputs (HDMI with connection state, Live TV),
  Network, Bluetooth, Picture, Sound, TV Settings, Google TV, Manage Apps and NovaTV Settings. Only what this TV offers
  appears.
- **Context menu.** Hold OK (or press Menu) on a tile: Open, Move, Add to or Remove from Top Row, Artwork, App Info,
  Hide from Home Screen. In Move the tile jiggles; the arrows move it, OK drops it and Back cancels.
- **Wallpapers.** Eight scenes of folded light (six dark, two light) rendered offline, or your own photos.
- **Light and dark.** Automatic follows the wallpaper; or choose Dark or Light.

## Settings

NovaTV Settings opens as a sheet on the right; the Home Screen stays visible beside it, so every change shows as you
make it. Rows show their value; OK opens a page, flips a switch or changes a value; sliders move with Left and Right.

| Page | Settings |
| --- | --- |
| Appearance | Automatic, Dark, Light |
| Wallpaper | Eight scenes, your photos, Add Photo |
| Home Screen | Columns (4 to 7), Tile Size, Spacing, Corner Radius, Tile Shape (16:9 or 5:3), App Names |
| Top Shelf and Top Row | Top Shelf on or off; Top Row Style (Glass, Clear, None) |
| Glass | Transparency, Blur, Edge Highlights |
| Motion | Animation Speed, Focus Zoom, Light Sweep, Shadows, Reduce Motion |
| Clock | Show (time and date, time, off), Position, 12/24-hour, Weight |
| Apps | Show Hidden Apps, Reset App Layout |
| Home App | Offer NovaTV as Home App (off by default) |

**Restore Default Appearance** resets every appearance setting and leaves your apps, their order and the Top Row
alone. **Artwork** (in a tile's menu) chooses between the TV banner, the app icon and your own picture: pick one
on the TV where it has a picker, or copy images to `Android/data/io.github.badr375.novatv/files/artwork/`.

Settings from 0.1.0 carry over: wallpaper (its scene maps to the nearest new one), columns, clock format, the Top
Row, the app order and hidden apps.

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

- Plain framework views, no dependencies, no WebView. The test build is under 1 MB, most of it the typeface and the
  wallpapers.
- **Liquid Glass without real-time blur.** The wallpaper is blurred once, at a small size, when it or the Blur
  setting changes; every glass surface draws the part of that image behind it, scaled up, re-toned, with a specular
  edge. A few textured shapes per surface.
- Wallpapers are pre-rendered images decoded once. Tile art and Top Shelf images are drawn once per app on a
  background thread.
- Focus, sway, light sweep and scrolling animate RenderNode properties or one shader matrix; nothing animates at rest.
  Settings that need new bitmaps (tile size, blur) wait until the slider stops.
- The clock follows `ACTION_TIME_TICK` and the network glyph a network callback, only while NovaTV is visible.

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

Built on CleanYourTV (MIT licence). Typeface: Inter 4 by Rasmus Andersson, SIL Open Font License 1.1
([licence](INTER-LICENSE-OFL.txt)), subset to Latin, Greek, Cyrillic and Vietnamese. The wallpapers and the icon
are generated by [`tools/make_wallpapers.py`](tools/make_wallpapers.py) and [`tools/make_icon.py`](tools/make_icon.py).
