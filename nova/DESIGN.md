# NovaTV design system

[Back to NovaTV](README.md)

## 0.3.0: the tvOS recreation

0.3.0 follows the approved Claude Design artboards (Home, Control Center, Grid, Tile Menu, Library, Top Shelf
Artwork, Import, Movie Search, Settings, Movie Database settings, Phone Upload), drawn from reference screenshots of
tvOS. Every size below is a pixel of a 1280 x 720 screen ([`Px`](src/main/java/io/github/badr375/novatv/Px.java)),
which is 1:1 on the MiTV-MOSR4. The arithmetic is in `LookMath` and unit-tested.

| Element | Reference |
| --- | --- |
| Top Shelf | Full-bleed artwork; top shade black 28% to clear over 260 px; title in Anton at (42, 34), 96 px on one line or 74 px on two, line height 0.92; "Press up for full screen" 13 px at 62% white, centred at y 494 |
| Top Row | Tiles 167 x 100, radius 15, at x 59 + 199n, y 550; tray (31, 526, 1218 x 148), radius 40, glass tinted rgb(96, 96, 100) at 30% |
| Focus | Scale 1.19, shadow 0 20 32 at 50%, a 160-degree sheen of white 30% fading by 46% |
| Grid | First row peeks at y 702; rows 156 px apart; in the grid everything moves up 486 px, the Top Shelf blurs (about 34 px), dims to 50% and grows 8%; the focused name, 15 px semibold, 16 px under the tile |
| Status capsule | Top 36, right 35, 34 px tall, radius 17: time 15 px semibold and a 26 px Control Center button |
| Control Center | Veil black 32%; time 22 px, Wi-Fi, white 42 px badge at (927, 35); grid at (927, 93), 320 wide, 14 x 12 gaps: Inputs 154 tall (radius 42, 64 px icon), capsules 70 tall (radius 35, two lines of 17 px); four 70 px circles at y 345; glass white 17%; focused controls turn white with dark content and grow 1.06x |
| Tile menu | Glass, 300 wide, padding 8, radius 26; items 48 tall, radius 18, 17 px semibold, icon on the right; above a Top Row tile, below a grid tile |
| Sidebar screens | Panel (24, 23, 225 x 674), radius 24, tinted rgb(98, 98, 106) at 36%; header 33 px badge and 16 px name; rows 214 x 47 every 52 px from y 86, radius 14, 31 px icon circle, 16 px medium; section titles at y 415; Done at y 615; focused rows white 96% with dark text, 1.03x |
| Content | From x 293; cards 214 x 120, radius 11, 240 apart, 1.1x on focus with the caption stepping down 8 px; hero title Anton 64 at (290, 196) |
| Settings rows | 934 wide, at least 60 tall, radius 20, white 12% glass; 17 px semibold name, 13 px line under it, value at 62% and a chevron; destructive red #ff6961 |
| Phone Upload | Panel (293, 120, 934 x 440), radius 30; QR code on a white 280 px card, 6-digit code at 44 px; alert 520 wide, radius 34 |

**Top Shelf artwork (0.3.1).** The order is: the app's own choice; with the Movie Database on, a backdrop of a
popular title the app streams (TMDB, availability from JustWatch); else scenery, a different photograph per app and
per day, with the app's logo (its icon and its name in Anton, 38 px, at 42, 34) and a soft corner shade baked under
it, so the photograph stays sharp. Over a streaming backdrop the title of what is shown sits under the logo (68 px,
58 px on two lines). Changing apps cross-fades the image (800 ms) and the text (out 160 ms, in 420 ms). The enlarged
banner composition is shown only when App Banner is chosen.

## 0.3.2: Liquid Glass

Apple describes Liquid Glass (WWDC25 "Meet Liquid Glass"; HIG, Materials) as a lens rather than a blur: it bends and
concentrates the light behind it, most strongly along its curved edge; highlights move with interaction and the
material lights up from within when touched; its tint and shadow adapt to what is behind it; larger pieces are
thicker and bend more; it appears by gradually increasing its lensing rather than by fading. It comes in two
variants: Regular, which softens and re-tones the content behind it, and Clear, which stays highly translucent and
needs a dimming layer (35%) over bright content. tvOS uses it for Top Shelf and Control Center.

The MiTV-MOSR4 (MT5867, Mali-G31 MC1, Android 11, API 30) has neither `RenderEffect` (API 31) nor runtime shaders
(AGSL, API 33), so NovaTV builds the lens from what Android 11 draws on the GPU:

| Apple's property | How NovaTV draws it | Cost |
| --- | --- | --- |
| Refraction at the edge | A triangle mesh per glass size, dense along the rim ([`GlassOptics`](src/main/java/io/github/badr375/novatv/GlassOptics.java)). Each vertex samples the backdrop from a point moved inwards by a precomputed Snell's-law profile: a squircle bezel (y = (1 - (1 - x)^4)^1/4), index 1.5, the light's path through the glass included. Drawn with `Canvas.drawVertices` and a `BitmapShader`. | Mesh built once per size (LRU of 24, under 64 KB each); one textured draw per surface |
| Thickness | Bezel = a quarter of the short side, 8 to 30 px; displacement up to 85% of it, so the tray and large panels bend more than pills | none |
| Regular / Clear | Regular samples a quarter-size softened copy of the backdrop; Clear samples the sharp image, with the 35% dimming over bright content | one 320 x 180 bitmap per backdrop |
| Adaptive tint | The backdrop's brightness under each surface (from the tiny frost copy) sets dimming and glow; light mode re-tones towards white | per redraw, no allocation |
| Specular rim and reactive light | A sweep gradient along the rim, rotated towards a light that follows the focus (520 ms, then still), plus an inner glow | redraws only during the move |
| Illuminate on interaction | Focused buttons lens 1.25x and lift | as focus |
| Materialize | Panels and pages ramp their lensing from 0 to 1 while they open | as the opening animation |
| Pages | Each page's glass bends that page's own backdrop: a half-size picture taken once it settles | two half-size buffers per open page |

**Rendering.** Full is the lens above. Optimized draws the same tint, rim and light on a flat softened backdrop, with
no mesh. Automatic starts on Full and, if a quarter of 90 consecutive frames take 25 ms or more (measured with
Android's FrameMetrics), switches to Optimized for the session and says so. Settings › Glass › Performance shows the
measured median, 95th and 99th percentile frame times and the app's memory (PSS, graphics and Java heap).

**Idle.** Nothing redraws at rest: the Top Shelf's Slow Pan is one 24-second drift per image, then still; the light
moves only when the focus moves; Home is hidden under full-screen pages so the GPU draws one screen, not two.

What is not copied: Apple's icons, SF Pro and SF Symbols, the reference films and every logo. The icons are
original line drawings on a 24-unit grid; the faces are Inter (text) and Anton (Top Shelf titles); the artwork is
the TV's real app banners and the person's own images or TMDB backdrops.

The sections below describe the 0.2.0 foundations that 0.3.0 keeps: Liquid Glass without real-time blur, focus
motion, colour and type tokens.

# 0.2.0 foundations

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
  and an elevation shadow. Transparency and Blur are user settings. (0.3.2 replaces the flat frost with the lens
  described under "0.3.2: Liquid Glass".)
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
