# NovaTV design system (0.2.0)

[Back to NovaTV](README.md)

How NovaTV looks and moves, and why. Grounded in Apple's Human Interface Guidelines (tvOS, Materials, Typography,
Layout, Color, Motion, Top Shelf, App icons, Alerts, Context menus) and the WWDC25 "Meet Liquid Glass" session,
adapted to a 1280 x 720 Android TV UI (960 x 540 dp, 213 dpi) on a MediaTek MT5867.

## What Apple's interfaces do

- **Content first, controls float above it.** Liquid Glass is a functional layer for navigation and controls (the
  Dock, Control Center, menus, sheets); content (app icons, artwork) is never glass. No glass on glass: inside a
  glass surface, use fills and vibrant text.
- **Glass is light, not a border.** It blurs and re-tones what is behind it, picks up its colour, adds specular light
  along its edges (brightest at the top-left), and casts a deeper shadow the larger it is. At rest it is quiet;
  interaction lifts it.
- **Focus is scale, light and shadow, never colour.** tvOS grows a focused 16:9 item about 1.09x (782 → 852 pt), lifts
  it on a soft shadow, sweeps light across it and lets it sway gently. The name appears under it.
- **One typeface, few weights.** SF Pro, mostly Medium. tvOS styles (1080p points): Title 1 76, Title 2 57, Title 3 48,
  Headline 38, Callout 31, Body 29, Caption 25/23; nothing below 23. Avoid Light and Thin.
- **Safe area and grid.** 80 pt at the sides, 60 pt top and bottom; grid gaps of 40 pt; 5 columns of 320 pt fill
  1920 - 160 exactly.
- **Concentric corners.** A container's radius is its child's radius plus the padding between them.
- **Top Shelf.** When a Dock app has no live content, tvOS shows its image flipped and blurred across the top.
- **Menus and alerts.** Context menus: few items, icons, no title, hide what is unavailable, most used first.
  Alerts: a title, a short message, at most three stacked buttons, default on top, Cancel last; Back cancels.
- **Motion is brief and purposeful.** Quick, precise feedback; never make people wait; Reduce Motion keeps fades and
  drops sway and elasticity.

## What made 0.1.0 look like an Android launcher

| 0.1.0 | Why it read as Android | 0.2.0 |
| --- | --- | --- |
| Outfit, a geometric display face, with Light weights | Not a system UI face; thin weights look cheap at 10 ft | Inter 4 (closest open face to SF Pro) with optical sizes; Regular, Medium, Semibold only |
| Radial colour blobs rendered at runtime | Flat, saturated, "gradient wallpaper" | Eight offline-rendered scenes of folded light with lit edges and cast shadows (six dark, two light) |
| A rim stroke on every tile and every control | Borders everywhere | Tiles have no border; only glass surfaces carry edge light |
| Glass tiles inside a glass Control Center | Glass on glass | One glass panel; platters inside are fills |
| Focus: 1.12x, flat shine, generic shadow | Too big, static | 1.09x (adjustable), directional light sweep, gentle sway that settles, deep soft shadow |
| Big app title plus "Hold OK…" hint | Instructional clutter | Top Shelf: the focused app's art, blurred and flipped, washes the top; a quiet title |
| Radii 14, 24, 26, 28, 30, 32 | Unrelated shapes | One concentric scale from the tile radius; continuous (squircle) corners on glass |
| Settings: one scrolling panel of chips | Web-form feel, no hierarchy, no preview | A tvOS-style sheet with pages, value rows, switches and sliders, and the Home Screen live beside it |
| Dimmed "unavailable" buttons | Noise | Hidden when the TV lacks them |
| Icon tiles with the name printed inside | Text inside icons | Icon centred on its own colour; the name appears on focus |

## Tokens

Sizes are dp on the 960 x 540 dp canvas: Apple's 1080p points / 2.

**Safe area:** 40 sides, 30 top and bottom. **Spacing unit:** 4.

**Type (Inter 4):**

| Style | Size | Weight | Use |
| --- | --- | --- | --- |
| Title 1 | 38 | Semibold, Display optical size, -1% tracking | Top Shelf title |
| Title 3 | 24 | Medium | Sheet titles, clock |
| Headline | 19 | Medium | Section titles, alert titles |
| Callout | 15.5 | Medium | Rows, menu items, tile names |
| Body | 14.5 | Regular | Values, messages, date |
| Caption | 12.5 | Medium | Footnotes, slider values |

Digits in the clock are tabular, so the time does not jiggle as it changes.

**Colour.** Dark: label white; secondary label (235, 235, 245) at 60%; tertiary at 30%. Light: label (28, 28, 30);
secondary (60, 60, 67) at 60%; tertiary at 30%. Accents from Apple's system palette, used sparingly: blue
(0, 145, 255) for selection, green (48, 209, 88) for switches that are on, red (255, 66, 69) for destructive actions.

**Radius (concentric).** Tile: 12% of the tile height, times the Corner radius setting. Top Row tray: tile radius +
tray padding. Panels 28; rows inside them 28 - 12 = 16; pills and switches fully round. Glass uses continuous
(superellipse) corners.

**Materials.**
- *Glass (regular).* Frost (the wallpaper blurred once at about 1/16 size) re-toned towards black (dark) or white
  (light), a faint white sheen, a specular edge brightest at the top-left with a softer echo at the bottom-right,
  and an elevation shadow. Transparency and Blur are user settings.
- *Fill.* Inside glass: white at 8% (dark) or black at 5% (light). Focused: near-opaque white with dark content, lifted.

**Motion.** Quick 150 ms, standard 260 ms, emphasised 380 ms; ease-out curve (0.2, 0, 0, 1); sheets and menus use the
iOS sheet curve (0.32, 0.72, 0, 1). The Animation speed setting scales every duration. Reduce Motion: fades only.

## Components

- **App tile.** Artwork clipped to the tile radius, no border. Focus: scale, elevation shadow, a light sweep from the
  direction focus came from, a 2.5 degree sway that settles, the name fading in below.
- **Top Row.** A glass tray, concentric with its tiles; or a borderless "floating" row; tray tint follows the theme.
- **Top Shelf.** The focused Top Row app's art, reduced to a few dozen pixels, blurred and flipped, with its alpha
  falling off towards the edges; cross-fades as focus moves. Can be turned off.
- **Status corner.** Date (secondary), time (tabular), network glyph; two round glass buttons.
- **Control Center.** One glass panel, top right: Inputs (large platter), Network, Bluetooth, Picture, Sound, then
  round shortcuts. Platters are fills; only what the TV supports appears.
- **Context menu.** A small glass panel beside the tile: icon and label rows, no title, unavailable items hidden,
  Hide last.
- **Alert.** Centred glass card: title, message, stacked buttons, default on top, Cancel last.
- **Settings sheet.** Glass on the right; the Home Screen stays visible on the left as a live preview. Rows: value
  rows with a chevron, switches, sliders (Left/Right), choice rows with a checkmark; pages slide in and out.

## Hardware adaptations

- Blur is precomputed: one tiny frost bitmap per wallpaper (and per blur setting), sampled through a shader.
- Wallpapers are pre-rendered WebP files, decoded once ([`tools/make_wallpapers.py`](tools/make_wallpapers.py) rebuilds
  them byte for byte).
- Tile art and Top Shelf art are drawn once per app, off the main thread, and cached.
- Focus, sway, sweep and scrolling animate RenderNode properties or one shader matrix; nothing animates at rest.
- Slider changes that need new bitmaps (tile size, blur) are debounced, so dragging stays smooth.
