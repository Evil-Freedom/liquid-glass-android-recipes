# iOS 26 Liquid Glass on Android — field notes, presets & reference shaders

**[Run the Android demo](demo/)** · [中文编译与移植说明](demo/README.md) · [Capsule behavior](docs/CAPSULE-1TO1.md) · [Full-bar glass, light & dark / 亮暗双主题调校](docs/FULL-BAR-MAGNIFICATION.md)

<p><img src="screenshots/settings.png" alt="Settings sample" width="270"> <img src="screenshots/grid.png" alt="Grid behind the tab bar" width="270"></p>

What actually makes glass look like glass — and why most "liquid glass" implementations read as *frosted plastic*.

This repo is the **recipe & tuning layer** distilled from a shipping dark-theme Android app (Jetpack Compose, minSdk 26) that uses:

- [`QWEA0/Liquid-Glass-Android`](https://github.com/QWEA0/Liquid-Glass-Android) (MIT, View system) for the bottom capsule nav + top text-only segmented bar;
- a custom **AGSL `RuntimeShader`** pipeline (`RuntimeShader` + `RenderEffect`, API 33+) for cards / dialogs;
- a **pure-Compose optics** fallback for small controls (buttons, chips, FABs).

> 中文速览：液态玻璃不是“一个背景模糊”，而是 **8 层效果叠乘**。本仓库把调过的参数、实测数据（L / sat）、踩过的坑和可参考的实现打在一起；先读 [docs/TUNING.md](docs/TUNING.md) 与 [docs/zh/为什么你做不出液态玻璃感-总纲.md](docs/zh/为什么你做不出液态玻璃感-总纲.md)。

---

## How we used AI

I directed the visual design and decided what to publish. I described how the glass should look and feel, reviewed successive builds, and pointed out where the effect fell short. For example, I wanted the moving lens to visibly refract the icons underneath it. I asked for further changes when the result still looked like a tinted selection highlight.

**AI tools did the parameter tuning under my direction.** They also wrote the integration and demo code, investigated rendering issues, ran tests, and drafted the documentation. I evaluated the results and decided which revisions to keep.

The native tab bar, its glass droplet, and the built-in drag animation come from [Liquid-Glass-Android](https://github.com/QWEA0/Liquid-Glass-Android). This repository shares the integration, presets, measurements, and runnable example. See [NOTICE](NOTICE.md) for third-party credits and licenses.

### AI 辅助开发说明

我负责确定视觉方向、提出需求、体验每轮效果，并决定哪些改动可以接受、哪些成果适合公开。比如，我希望拖动胶囊时能看到下方图标发生折射。如果看起来还像一块半透明的选中底色，我就指出差异，让 AI 继续调整。

**具体参数由 AI 在我的指挥下调试。** AI 还负责编写接入代码和示例程序、排查渲染问题、执行测试、整理文档。我根据实际效果反馈问题，决定保留哪些版本。

原生标签栏、透明玻璃滴和内置拖动动画来自上游 Liquid-Glass-Android。本仓库分享接入方法、调参方案、测量记录和可运行示例。第三方署名和许可见 [NOTICE](NOTICE.md)。

## 1. The 8-layer recipe

Blur is only layers 1–2. Skip any of 3–8 and the material stops reading as glass.

| # | Layer | What it does | Missing → |
|---|---|---|---|
| 1 | Real backdrop capture | Feed the shader what is *behind* the glass (sibling view / shared texture), never the glass's own layer | samples itself → grey block / whole-screen mush |
| 2 | Blur + **saturation boost** | `blur(20px) saturate(180%)` — glass *purifies* the backdrop | washed out / grey (saturation collapses) |
| 3 | Edge refraction lens | Parabolic displacement `√(1 − inside²)`: zero at centre, steep at rim | flat plate, no "lens" |
| 4 | Chromatic dispersion | R/G/B sampled at different offsets near the rim | clean plastic frame |
| 5 | Edge optics | Lit rim (top) + dim rim (bottom) + inner shadow + top highlight + sheen | no "thickness", looks like a sticker |
| 6 | Luminance-adaptive tint | Bright backdrop → heavier tint for contrast; dark → lighter to stay translucent | unreadable on bright / dead grey on dark |
| 7 | Dither | ±0.5/255 hashed noise | visible 8-bit bands after large-radius blur |
| 8 | Motion | Spring press deform (±0.12), capsule widen-then-settle on select, tilt-driven highlight | static sticker — never "liquid" |

Plus two preconditions: **the backdrop must have something to bend** (glows / gradient ramp / content), and **optics must be tiered by element size**.

### Measured failure signature (dark theme, same screenshot, region averages)

| Region | L | sat | Verdict |
|---|---|---|---|
| Page background `#151820` | 23.8 | 13.0 | baseline |
| Nav capsule bar (done right) | 72–86 | **13.7** | saturation preserved → reads as glass |
| Cards (shared params, white tint + sheen) | 95–149 | **7–10** | washed out |
| Action row (same params, small surface) | 81–121 | **1.6–6.0** | grey, not glass |

One parameter set shared by a 62 dp bar and a 150 dp card is the single biggest cause of "off" glass: `sheen 7.5 %` is a highlight on a 62 dp strip and a +19-grey veil on a 150 dp card. **Tier by short side (≤ 72 dp = small).**

---

## 2. Three implementation paths

| Path | Stack | Use for | Maturity in our app |
|---|---|---|---|
| **A · Native control library** | `LiquidGlassTabBar` from `QWEA0/Liquid-Glass-Android` (AAR, View) | capsule nav bars, segmented bars | shipped — bottom 5-tab + top 4/3 text-only segments |
| **B · AGSL shader** | `RuntimeShader` (API 33+) + `RenderEffect.createRuntimeShaderEffect` + shared 0.35× backdrop bitmap | cards / dialogs / large surfaces | reference shader in [`reference/shader/OriginGlassShader.kt`](reference/shader/OriginGlassShader.kt) |
| **C · Pure-Compose optics** | gradient fill + 1.6 px top/bottom rim lines + inner shadow | buttons / chips / FABs — A/B cost isn't worth it at 34–52 dp | reference tokens in [docs/TUNING.md](docs/TUNING.md) §6 |

**Do not put an AAR glass bar inside the Compose content layer.** `backdropSource` must be a *sibling* of the bar; if it becomes an ancestor, display-list recording recurses and crashes (`Recording currently in progress`). The same rule is why path B needs a *shared* backdrop bitmap instead of reading "its own layer".

---

## 3. Dark-theme preset for `LiquidGlassTabBar` (v2.0.11, measured)

| Knob | Bottom nav (5 tabs, icon + label) | Top segmented bar (text-only) |
|---|---|---|
| slot height | 62 dp | **40 dp** |
| capsule height | 54 dp (ratio 0.871) | 34.8 dp (same ratio) |
| inner pad / side margin | 4 dp / 12 dp | 4 dp / 12 dp |
| corner radius | library default (≈0.355 × h = 22 dp) | **explicit `height / 2` (20 dp)** |
| `enableDynamicBackground` | true | true — **do not disable on one bar only** |
| `enableBackdropBlur` / `highQualityBlur` | true / true | true / true |
| `enableChromaticDispersion` | true (API 33+) | true |
| `enableEdgeHighlight` / `enableShadow` | true / true | true / true |
| `refractionHeight` | **6 dp** | 6 dp × 0.94 |
| `glassTint` | `0x2AFFFFFF` (16 % white) | × 0.94 alpha → `0x27FFFFFF` |
| `selectedTintColor` | `0x2EFFFFFF` | same |

Why these numbers:

- **`refractionHeight = 6 dp`**, not 40 dp: at the screen bottom the bar samples off-screen pixels and picks up the previous frame (ghost text under the bar). 6 dp keeps edge distortion without overscanning.
- **Top bar must set `cornerRadius = height / 2`**: default ratio gives 14.2 dp on a 40 dp bar while the droplet is 34.8 dp tall (radius 17.4 dp) — the capsule ends up *rounder than its track*, the arcs cross and the capsule looks like it "bulges out". 20 dp makes both arcs concentric with an even 4 dp gap.
- **`selectedTintColor` only colours the selected label** (`updateTabStyles()` → `setTextColor`); it does not tint the capsule. At 18 % white the selected label can read dimmer than unselected ones; use an opaque ink if you need legibility on light glass (design choice, not a bug).
- **`selectedIndex` set in the constructor gets overwritten on measure** — re-apply it in `post { selectedIndex = … }`.

---

## 4. Text-only tabs need a layout pass

In v2.0.11 the `icon == null` branch of `setTabs()` sets no `gravity` (defaults LEFT), hard-codes 14 sp and keeps the column padding `(4, 12, 4, 12) dp` — in a 40 dp bar the label box ends up ~8 dp tall, so glyphs get clipped and the text sits 35 dp left of the column centre.

We fixed it with a post-pass (`polishTabLabels`) that sets row/cell/label heights and widths to `MATCH_PARENT`, zeroes the cell's vertical padding, and sets `gravity = CENTER`, `textSize = 12sp`. Result: centre offset ≤ 0.8 dp, no clipping, ~4 dp breathing room in a 40 dp bar. `updateTabStyles()` only resets text colour on selection change, so the fix survives.

Full code + measurements: [docs/TUNING.md](docs/TUNING.md) §3; working source: [`reference/nav/NavTabLabelAlign.kt`](reference/nav/NavTabLabelAlign.kt).

---

## 5. Motion is half the effect

**Reproducing the Android bottom bar?** Start with [the capsule spec, §§3–4](docs/CAPSULE-1TO1.md) and [the material setup](reference/nav/NavGlassBarFrozen.kt). The host supplies a sibling backdrop. The frosted rail samples the page. The clear droplet samples the rendered parent bar, including its icons and labels. Scaling a gradient behind those labels leaves their pixels unchanged.

In the measured app build, selection takes 380 ms with `OvershootInterpolator(1.1f)`. Horizontal stretch grows with travel distance up to 22% at three tab widths. Vertical compression is 0.55 times the stretch. Drag scale is 1.06 on both axes. The AAR owns this motion. Applying the examples below on top will change it.

For a WebView port, test a high-contrast grid and label strokes through the moving lens. Compare press, drag and release against the native control. Check whether performance fallbacks suspend displacement during touch. A still frame cannot verify this.

### Optional motion for custom controls

| Effect | Formula / source |
|---|---|
| Press deform | damped spring: stiffness 420, damping 28, output clamped to **±0.12** (= glass, not rubber). [`reference/motion/LiquidSpring.kt`](reference/motion/LiquidSpring.kt) |
| Custom capsule morph | width `× (1 + 0.30·sin(π·t))`, position quadratic ease `1 − (1 − t)²` |
| Tilt-driven highlight | `TYPE_ROTATION_VECTOR` (orientation, not gyro rate) → light offset, normalised ±0.8, one-pole low-pass α = 0.1. [`reference/motion/GyroGlow.kt`](reference/motion/GyroGlow.kt) |

---

## 6. Pitfalls (each cost us a debugging session)

| Symptom | Cause | Fix |
|---|---|---|
| Crash `Recording currently in progress` | glass bar inside its own backdrop source | keep bar & source as siblings (AAR) / shared backdrop bitmap (AGSL) |
| Glass looks washed out | un-tiered parameters; saturation direction reversed | tier by short side; `saturation 1.40` large / `0.45` small; `sheen 0.020 / 0.075`; `topHighlight 0.060 / 0.160` |
| App crashes at launch on Android 11/12 | AAR fork with `.so` stripped calls native classes from `catch (Exception)` code | keep `.so`, or force `BlurMethod.BOX_BLUR`, disable dispersion + aberration, and reflect into the private `droplet` view to set the same switches |
| Crash `colors must have length of at least 2` | single-stop `Brush.verticalGradient(listOf(color))` | always ≥ 2 stops |
| Text clipped in tab bar | default 14 sp + 12 dp vertical padding in a 40 dp bar | layout pass above (12 sp + MATCH_PARENT) |
| Blank dead band at top after the bar scrolls away | top clearance implemented as a `Spacer` *outside* the scroll container | put it in `contentPadding.top` of the list (`= top margin + slot height`, e.g. 96 dp) |
| Dark control "hole" on a card | control glass darker than container glass | upper glass must be **lighter** than what it sits on |
| White text on light CTA / selected chip unreadable | white-on-light | opaque ink `#11141A`; for selected chips use `TextPrimary` + brighter fill + brighter rim — don't invert label colour |

---

## 7. Repo map

```
docs/TUNING.md                 full field notes (presets, measurements, workarounds, clearance rules)
docs/zh/                       Chinese originals: the 8-layer overview + parameter quick reference
reference/nav/                 working AAR material spec, frozen material application, text-label fix
reference/shader/              OriginGlassShader.kt (per-component AGSL: SDF + 7-tap dispersion +
                               adaptive tint + dual rim + inner shadow + dither), LiquidGlass.kt (band lens w/ RGB split)
reference/motion/              LiquidSpring.kt, GyroGlow.kt
demo/                          runnable Android settings example with Gradle wrapper
screenshots/                   emulator captures of the settings demo
```

The [Android demo](demo/) uses the shared navigation sources directly. Other reference files are standalone examples of individual effects.

---

## 8. Honest gaps

- **Progressive blur pyramid** (OriginOS 7 spec: 7 tiers `0/4/16/40/72/96/128 px`, peak 143 px — the scroll-edge "content melts under the bar" effect) is **not implemented** here; our per-component blur is a fixed 5×5 kernel (~3–8 px), about 1/10 of the spec depth. QWEA0 ships a scroll-edge blur; that's the right tool for it.
- **Outer drop shadow** on glass surfaces is spec'd but not implemented here (we only have inner shadow).
- Everything is **Android View / Compose, single app**; no Compose Multiplatform, no iOS.
- Only tuned for a **dark theme**; light theme numbers would need re-measurement.

---

## 9. License & credits

- This repo's notes, snippets and reference code: **MIT** — see [LICENSE](LICENSE) and [NOTICE.md](NOTICE.md).
- [`QWEA0/Liquid-Glass-Android`](https://github.com/QWEA0/Liquid-Glass-Android) — MIT. The preset and library findings above come from integrating v2.0.11; the demo bundles a modified AAR with its [MIT license](demo/app/libs/LICENSE.txt).
- [`Kyant0/AndroidLiquidGlass`](https://github.com/Kyant0/AndroidLiquidGlass) — Apache-2.0; its AGSL work explores the same effects on Compose Multiplatform and is worth reading alongside this.
- [`chrisbanes/haze`](https://github.com/chrisbanes/haze) — Apache-2.0; used as the "blur-only" control in our comparisons.

Found a mistake or have better measured numbers? Issues and PRs welcome — the goal is that the next person gets the *look* without repeating the detours.
