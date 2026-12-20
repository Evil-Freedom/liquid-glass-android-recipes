# Liquid Glass on Android — Field Notes & Tuning Preset (Dark Theme)

> Source: a production Android app (Jetpack Compose, dark-only theme, minSdk 26) built on
> `QWEA0/Liquid-Glass-Android` for the capsule navigation and on a custom AGSL shader
> for cards/dialogs. Everything below was measured on device (320 dpi, 780×1688) or
> derived from the library bytecode. Numbers are reproducible; treat them as a starting
> preset, not as universal truth.

---

## 1. What "looks like iOS 26" actually consists of

Blur is only layer 1–2 of 8. Missing any of 3–8 reads as "frosted plastic":

1. Real backdrop capture (sibling view / shared texture — never the component's own layer)
2. Blur + **saturation boost** (iOS uses `saturate(180%)`; the glass *purifies* the backdrop)
3. Edge refraction (parabolic displacement: zero at center, strongest at edge)
4. Chromatic dispersion at the rim (R/G/B sampled at different offsets)
5. Edge optics: lit rim (top) + dim rim (bottom) + inner shadow + top highlight + sheen
6. Luminance-adaptive tint (brighter backdrop → stronger tint for legibility; darker → lighter)
7. Dither ±0.5/255 to break 8-bit banding after large-radius blur
8. Motion: spring press deform, capsule widen-then-settle on selection, tilt-driven highlight

Plus two preconditions: the backdrop must have something to bend (glows / gradient ramp /
content), and optics parameters must be tiered by element size.

**Measured failure signature when 2–7 are done wrong** (same screenshot, sampled regions):

| Region | L | sat | Verdict |
|---|---|---|---|
| Page background `#151820` | 23.8 | 13.0 | baseline |
| Nav capsule bar (done right) | 72–86 | **13.7** | saturation preserved → glass reads as glass |
| Cards (white-tint + sheen + luminosity fused) | 95–149 | **7–10** | weak / washed out |
| Action row (same params on small surface) | 81–121 | **1.6–6.0** | grey, not glass |

Root cause: one parameter set shared by a 62 dp bar and a 150 dp card. `sheen 7.5%` is a
highlight on a 62 dp strip and a +19-grey veil over a 150 dp card. Tier by short side
(≤72 dp "small" vs >72 dp "large").

---

## 2. `LiquidGlassTabBar` preset used in production (v2.0.11)

| Knob | Bottom nav (5 tabs, icon+label) | Top segmented bar (4 / 3 tabs, text-only) |
|---|---|---|
| slot height | 62 dp | **40 dp** |
| capsule height | 54 dp (ratio 54/62 = 0.871) | 34.8 dp (same ratio) |
| inner pad | 4 dp | 4 dp |
| side margin | 12 dp | 12 dp |
| corner radius | library default (22 dp ≈ 0.355 × height) | **explicit `height / 2` (20 dp) — full capsule** |
| `enableDynamicBackground` | true | true (do **not** disable it for the top bar) |
| `enableBackdropBlur` / `highQualityBlur` | true / true | true / true |
| `blurMethod` | SMART (API 33+) | SMART |
| `enableChromaticDispersion` | true (API 33+) | true |
| `enableEdgeHighlight` / `enableShadow` | true / true | true / true |
| `refractionHeight` | 6 dp | 6 dp × 0.94 |
| `glassTint` | `0x2AFFFFFF` (16 % white) | × 0.94 alpha → `0x27FFFFFF` |
| `selectedTintColor` | `0x2EFFFFFF` | same |

Why these numbers:

- **`refractionHeight` 6 dp, not 40 dp.** At the bottom edge of the screen the bar samples
  off-screen pixels; with a large refraction height it picks up the previous frame and you
  get ghost text under the bar. 6 dp keeps edge distortion without overscanning.
- **Top bar must set `cornerRadius = height / 2`.** The default radius ratio (22/62) yields
  14.2 dp on a 40 dp bar, but the droplet (capsule) is 34.8 dp tall → its radius is 17.4 dp.
  The capsule ends up rounder than its track, the two arcs cross and the capsule looks like
  it "bulges out". 20 dp > 17.4 dp makes both arcs concentric with an even 4 dp gap.
- **`scale = 0.94` for the top bar** applies only to refraction height and tint alpha
  (absolute thickness quantities). Everything else is identical to the bottom bar, so the
  two read as the same material side by side.
- **`selectedTintColor` is a label colour, not a capsule tint.** In `updateTabStyles()` it
  only feeds `setTextColor()` for the selected label. The capsule's brightness comes from
  the droplet glass itself. (At 18 % white the selected label can look *dimmer* than
  unselected labels; if you need legibility on light glass, set it to an opaque dark ink
  like `0xFF11141A` — but that is a design choice, not a bug fix.)
- **Never disable `enableDynamicBackground` on one bar only.** A disabled background makes
  that bar a static frosted plate while the other one stays "live glass"; side by side the
  difference is immediately visible.

---

## 3. Text-only tabs need a layout pass (decompiled from the AAR)

`setTabs()` has two branches:

```java
if (item.getIcon() != null) {
    root.setGravity(17);           // CENTER — only set in this branch
    label.setTextSize(10f);
} else {
    // pure-text branch:
    //  - no gravity set → TextView defaults to LEFT
    //  - text size hard-coded 14sp
    //  - column padding (4dp, 12dp, 4dp, 12dp) → in a 40dp bar the row box is only 8dp tall
    //  - label is added wrap_content
}
```

Measured on device before fixing: a column's centre is 389.5 px, the text centre 319.5 px
(35 dp to the left); the label's TextView is only 16 px tall while 11 sp text needs ≈32 px,
so glyph tops/bottoms are clipped.

**Workaround without touching the AAR** (set once after `setTabs`; `updateTabStyles()`
only resets text colour on selection change, so gravity / size / layout params survive):

```kotlin
fun LiquidGlassTabBar.polishTextOnlyLabels() {
    val row = (0 until childCount).map { getChildAt(it) }
        .firstOrNull { it is LinearLayout } as? LinearLayout ?: return
    row.layoutParams.height = MATCH_PARENT; row.layoutParams = row.layoutParams
    for (i in 0 until row.childCount) {
        val cell = row.getChildAt(i) as? ViewGroup ?: continue
        cell.layoutParams.height = MATCH_PARENT; cell.layoutParams = cell.layoutParams
        cell.setPadding(cell.paddingLeft, 0, cell.paddingRight, 0)   // drop 12dp vertical
        for (j in 0 until cell.childCount) {
            val label = cell.getChildAt(j) as? TextView ?: continue
            label.layoutParams.width  = MATCH_PARENT                 // width too: wrap_content makes centering useless
            label.layoutParams.height = MATCH_PARENT
            label.layoutParams = label.layoutParams
            label.gravity = Gravity.CENTER
            label.textSize = 12f                                      // 14sp → 12sp
        }
    }
}
```

Result: centre offset ≤ 0.8 dp across all tabs; glyphs no longer clipped; 12 sp in a 40 dp
bar leaves ~4 dp breathing room top and bottom.

> Suggestion for upstream: apply this inside the pure-text branch itself (or expose a
> `textSize` / `gravity` option), so users of `setTabs(titles)` don't need a post-pass.

---

## 4. Two smaller findings worth documenting

1. **`selectedIndex` is overwritten after attach.** Setting it right after construction
   gets recalculated by the library on measure. Re-apply in `post { selectedIndex = … }`.
2. **`syncDroplet()` sizes the capsule from the column's root view.** `setCornerRadius(999f)`
   then makes the capsule a pill of that height. Consequence: capsule radius = height / 2
   and clearance = (slot − capsule) / 2. Keep `capsuleHeight × 0.5 ≤ (slotHeight − capsuleHeight) / 2`
   or arc tops get clipped into a flat edge (we hit this with a 62 dp slot + 54 dp capsule
   and only 4 dp inset — it shows up as a square-ish bright corner on the selected pill).

---

## 5. Content clearance for a bar that scrolls away

If the segmented bar scrolls with the page (translationY driven by scroll offset), make
the clearance part of the list's `contentPadding.top`, **not** a Spacer above the scroll
container. A Spacer lives outside the scrolling content: once the bar scrolls away that
area can never be filled and stays as a permanent blank band, clipping the first row.
Values used: `topInset = slotTop (56 dp) + slotHeight (40 dp) = 96 dp`; list top padding
= 96 dp; then content starts 16 dp below the bar's bottom edge at rest and flows under
the bar while scrolling.

---

*Notes compiled 2026-12-21 from a shipping app using liquidglass v2.0.11 (MIT).
Verify against current `main` before filing a PR — later releases may already cover
parts of §3–§4.*
