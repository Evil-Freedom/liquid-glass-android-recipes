# 液态胶囊 · 1:1 还原规格（底栏 + 顶栏 + 全部动效 / 图标）

> 本文记录原生 Android 实测版本。跨栈移植需逐帧验证，尤其要确认拖动期间清透滴仍能采样图标和文字。
> 参考实现：Android View + `QWEA0/Liquid-Glass-Android` v2.0.11；我们的项目源码与冻结参数在
> `Zing-LiquidGlass-FX-Core-Pack-v1` / `Zing-GlassUI-ReusePack-v1` 两个包里。
> 实测设备：780×1688 @320dpi（Android 15）。

---

## 1. 先定位「灰蒙蒙 + 没有放大」的两个根因

这两个是独立的问题，别混在一起调。

| 症状 | 真正的原因 | 修法 |
|---|---|---|
| **一片灰蒙蒙** | 只做了 `blur + 半透明白/tint`；或者把「纯 Compose 仿真玻璃」（渐变底 + 亮边线）拿来画胶囊；或者关闭了 `enableDynamicBackground` / tint 调太高 | 胶囊必须是**真实采样背景**的折射玻璃；`glassTint = 0x2AFFFFFF`（16% 白）不动；两条 bar 的 `enableDynamicBackground = true`；仿真玻璃只能用在 ≤52dp 的小控件上，**不能拿来画胶囊** |
| **没有放大/液体感** | ① 选中胶囊只是「画出来的白色圆角块」，不是独立的玻璃透镜层；② 或虽是玻璃层，却开着背景模糊（清透放大镜变成磨砂块）；③ 或折射高度/斜面为 0、滴下面没有图标可折；④ 没有滑动拉伸 / 过冲 / 拖拽 | 单独一层 **droplet**（§3）：`enableBackdropBlur=false`、`cornerRadius=999f`、`bevelWidth=8dp`、`refractionHeight=4dp`、`dispersionStrength=0.04f`，它采样**标签行**（下面的图标与文字）；再照抄 §4 动效 |

**一句话拆开**：整条 bar 是**磨砂**的（模糊 + 16% 白 + 提饱和），选中**滴**是**清透**的（不模糊、边缘弯折、轻微色散），透过滴看选中图标时边缘被"推近"——这就是「放大」。整条都模糊 = 灰蒙；整条都不模糊 = 没层次。

---

## 2. 底栏结构（5 tab，实测 y 1578 / 高 62dp 口径）

| 项 | 值 |
|---|---|
| 条高 | **62dp**（胶囊 54dp，上下内缩各 4dp） |
| 左右外边距 | **12dp** |
| 底部外边距 | **20dp**（在系统导航栏之上） |
| 条内 padding | **4dp**（四边） |
| 轨道圆角 | **22dp**（= 62 × 0.3548） |
| 列宽 | 内区等分 5 列，无额外 gap：`(条宽 − 8dp) / 5` |
| 每列 | 垂直居中 LinearLayout，`gravity=CENTER`，padding 2dp / 7dp |
| 图标 | `ImageView` **26×26dp**，24 网格白色描边矢量，线宽 2.2、圆头圆角 |
| 文字 | 图标下 `topMargin=2dp`，**10sp**，`sans-serif-medium`，单行 |
| 文案 / 图标 | 今日 `fd_ic_nav_today` · 计划 `plan` · 数据 `data` · 饮食 `diet` · 我的 `me` |
| 未选中文字色 | `0xB8FFFFFF`（72% 白；浅色背景自动翻黑，库按背光判断） |
| 选中文字色 | `selectedTintColor = 0x2EFFFFFF`（18% 白；正是我们截图里选中字偏淡的样子） |
| 整条按压缩放 | **关闭**（`enablePressEffect=false`，按压交给我们自己的滴动效） |

> 图标路径在 `Zing-GlassUI-ReusePack-v1/assets/res/drawable/fd_ic_nav_*.xml`（24×24、白描边、运行时染色）。

---

## 3. 滴（droplet）—— 放大液体的本体

- 单独一个玻璃 View（`LiquidGlassView`），**叠在标签行上方**（`addView` 在 `tabsRow` 之后），折射的是它下面的图标与文字。
- 位置 / 尺寸：`translationX/Y` 对准当前选中列；`w × h = 该列 root 的宽 × 高`；`cornerRadius = 999f`（按高度自动收成胶囊）；静止 `scaleX = scaleY = 1`。
- **参数（一个都不能改）**：

```
enablePressEffect      = false
enableBackdropBlur     = false     // 清透放大镜，绝对不能模糊
cornerRadius           = 999f
bevelWidth             = 8dp       // 斜面窄
refractionHeight       = 4dp       // 折射浅
dispersionStrength     = 0.04f
```

- 空 tab 时 `visibility=GONE`；每帧移动时 `invalidate()` 重新采样，弯折才会跟着滴走。

---

## 4. 动效（原生版本逐帧公式）

### 4.1 点击切换

```
targetX = tabsRow.left + tab.left − paddingLeft
targetY = tabsRow.top  + tab.top  − paddingTop
dist = targetX − startX               // |dist| < 0.5px 直接落位
stretch = 0.22 × min(1, |dist| / (tab.width × 3))   // 最远拉伸 22%
时长 380ms，位移插值 OvershootInterpolator(1.1f)
每帧 t ∈ [0,1]：
    s = sin(π × min(t × 1.15, 1))
    scaleX = 1 + stretch × s
    scaleY = 1 − 0.55 × stretch × s          // 等体积压缩
    bulge = (scaleX − 1) × w / 2
    x = clamp(startX + dist × overshoot(t), bulge, rowW − w − bulge)
    translationX = x; translationY = targetY; invalidate()
结束（未取消）：scale 归 1，syncDroplet() 精确落位
被新点击打断：取消旧动画，从当前位置继续（不瞬移）
```

### 4.2 拖拽

```
整条 bar 接管触摸（onInterceptTouchEvent 返回 true）
|x − downX| > touchSlop → 进入拖拽：
    取消进行中的动画
    droplet.scaleX = droplet.scaleY = 1.06f     // 微微鼓起
移动：
    localX = fingerX − paddingLeft − w / 2
    translationX = clamp(localX, bulge, rowW − w − bulge)
    invalidate()
松手：
    按滴中心找最近的一列（nearestTabIndex）
    selectTab(nearest, animate = true)          // 走过冲 + 拉伸
触控取消：
    动画回到当前 selected 列
普通点击（未拖拽）：
    按 x 命中列（tabIndexAt(x)）选择
```

### 4.3 视觉验收（动起来才对）

- 点「今日 → 我的」：滴**先拉长再收拢**（横向最多 +22%、纵向 −12%），并**冲过**目标一点（1.1 过冲）再弹回。
- 拖滴经过其它图标：图标在滴的弧边被**弯折 / 推近**（放大镜感），滴内保持清晰不糊。
- 滴永远不超出轨道两端（拉伸越大越贴边，像液体抵住壁）。

---

## 5. 顶栏（纯文字分段条）1:1

| 项 | 值 |
|---|---|
| 槽高 | **40dp** |
| 距顶 | **56dp**（状态栏下沿起算） |
| 左右外边距 | 12dp |
| 轨道圆角 | **20dp = 高 / 2**（全胶囊；不设则默认 14.2dp，滴 34.8dp 半径 17.4dp，滴比轨道更圆 → 弧线交叉"鼓出"） |
| 条目 | `TabItem(title, null)` 纯文字分支（元数据/图标传 null，不建 ImageView） |
| 文案 | 数据页：进度 / 复盘 / DNA / 小米；我的页：目标 / 器械库 / 设置 |
| 字号与版式 | post-pass：row/cell/label 宽高 `MATCH_PARENT`；cell 上下 padding 清零（保左右 4dp）；label `gravity=CENTER`、`textSize=12f` |
| 文字色 | 未选 `0xB8FFFFFF`，选中 `0x2EFFFFFF` |
| 材质缩放 | `scale=0.94`：只把 `refractionHeight` 与 `glassTint` alpha ×0.94（`0x2AFFFFFF → 0x27FFFFFF`），其它与底栏完全相同 |
| 跟随滚动 | `NestedScrollConnection.onPostScroll(consumed)` 累加 → `wrap.translationY = −min(px, 96dp)`；切段归零；列表 `contentPadding.top = 96dp`（**不要**用容器外 Spacer） |

> 纯文字分支库默认 `padding(4, 12, 4, 12)` + 14sp，在 40dp 条里内容高只剩 16dp → 上下裁字；
> 不修时我们实测字被切。post-pass 后居中偏差 ≤ 0.8dp、上下各 ~4dp 余量。

---

## 6. 整条 bar 的材质参数（`applyNavGlassSpec`）

| 参数 | 值 | 说明 |
|---|---|---|
| `enableDynamicBackground` | `true` | 关掉 = 静态磨砂板，与"活玻璃"并排一眼穿帮 |
| `enableBackdropBlur` | `true` | 条体是磨砂 |
| `blurMethod` | API ≥ 33 `SMART`；< 33 `BOX_BLUR` | < 33 的 SMART 走 CPU native，无 `.so` 的 fork 会启动崩 |
| `highQualityBlur` | `true` | |
| `enableChromaticDispersion` | API ≥ 33 `true` | 边缘色散；< 33 关 |
| `enableEdgeHighlight` | `true` | 边缘高光 |
| `enableShadow` | `true` | 投影 |
| `refractionHeight` | `int(6dp × scale × density)` | 条在屏幕最底会向屏幕外采样，>6dp 出现底部"文字残影" |
| `glassTint` | `0x2AFFFFFF`（顶栏 ×0.94 → `0x27FFFFFF`） | 只动 alpha |
| `selectedTintColor` | `0x2EFFFFFF` | 只改**选中标签**的颜色，不染胶囊 |

> API < 33 且使用去掉 `.so` 的 fork 时：还要反射私有 `droplet`，同样设 `BOX_BLUR`、关色散、关色差——照 `reference/nav/NavGlassBarFrozen.kt`。

---

## 7. 素材（符号）清单

| 用途 | 资源 |
|---|---|
| 底栏 5 图标 | `fd_ic_nav_today` `fd_ic_nav_plan` `fd_ic_nav_data` `fd_ic_nav_diet` `fd_ic_nav_me` |
| 其它自绘图标（共 58 枚） | `Zing-GlassUI-ReusePack-v1/assets/res/drawable/fd_ic_*.xml` |
| 规范 | 24×24 viewport，`strokeColor=#FFFFFFFF`，`strokeWidth=2.2`，round cap/join，运行时按前景色 tint |
| 字体（数字等宽，非导航必需） | JetBrains Mono（OFL 1.1） |

---

## 8. 如果你的项目跑不了 Android View AAR

**CSS 的 `backdrop-filter: blur()` 永远做不出放大**——它只能模糊/提亮，不能位移采样。
要做 1:1 的放大，必须实现**真位移折射**：

| 技术栈 | 做法 | 参考 |
|---|---|---|
| Jetpack Compose（API 33+） | `RuntimeShader` + `RenderEffect.createRuntimeShaderEffect`：抛物线透镜位移 `√(1−inside²)` + RGB 三通道偏移 1.15/1.00/0.90 + 5×5 高斯 | `reference/shader/LiquidGlass.kt` |
| Web | SVG `feDisplacementMap`（径向边缘位移贴图，滴层不糊、内区位移 0）+ 可选 `backdrop-filter: blur() saturate()` | 本仓库之外常见实现；关键是位移贴图 |
| Flutter | `FragmentProgram`（位移） + `BackdropFilter`（只给 bar 的底层，滴层不要模糊） | — |
| 原生 Canvas / OpenGL | 采样帧缓冲按到边缘距离偏移，RGB 分离，色散只在边缘 1–2px | — |

**最小验收**：① 滴内部清晰可读（不模糊）；② 滴边缘 1–2px 图标被弯折/错位、带极轻色散；③ 滴滑动时图标随弧边被拉扯变形；④ 整条 bar 能透出滚动页面内容的明暗变化。四条缺一就不是放大胶囊，是灰色圆角块。

---

## 9. 验收清单

- [ ] 底栏 62dp 高 / 左右 12dp / 底 20dp / 内 padding 4dp / 轨道圆角 22dp；5 列等宽
- [ ] 胶囊与列同尺寸（内高 54dp），上下左右各 4dp 间隙、四角完整半圆
- [ ] 滴：清透不模糊、边缘 4dp 折射 + 8dp 斜面 + 0.04 色散（静止截图放大看边缘图标有弯折）
- [ ] 点相邻列：380ms、1.1 过冲、越远拉伸越大（≤22%）、到位弹回、不越轨道
- [ ] 按住滴拖动：1.06 鼓起、跟手、不越界、松手吸最近列
- [ ] 整条透出背景（滚动时条内亮度/颜色跟着变）；选中字色 = `0x2EFFFFFF`
- [ ] 顶栏 40dp、圆角 20dp、12sp 居中、纯文字无图标；跟随滚动 1:1、回顶精确复位

---

## 10. 踩过的坑（按这个排错）

| 现象 | 原因 | 修法 |
|---|---|---|
| 灰蒙蒙、像一块灰板 | 用了渐变+描边的"仿真玻璃"；或关了动态背景；或 tint 太高 | §1；仿真法只用于 ≤52dp 小控件 |
| 有玻璃层但无放大 | 滴开了 backdrop blur / 折射与斜面为 0 / 滴下没有图标可折 | §3 参数原样照抄 |
| 选中"胶囊"没层次 | 整条一起模糊，滴没有独立出来 | 滴必须单独一层、压在标签行之上 |
| 顶栏胶囊鼓出轨道 | 40dp 条没设 `cornerRadius = 20dp` | §5 |
| 顶栏字贴边/被裁 | 没做纯文字 post-pass（12dp 上下 padding + 14sp 挤 40dp） | §5 |
| 滚动后条"飞走"/回不来 | 用 `onPreScroll` 累加手势增量（fling 不经它） | 用 `onPostScroll(consumed)` |
| Android 11/12 启动崩 | 无 `.so` fork 上用了 SMART/色散/色差 | §6 注 + `NavGlassBarFrozen.kt` |
| 拖动到两端出现黑边 | 拉伸超出轨道时采不到背景 | `bulge` 钳制：`x∈[bulge, rowW−w−bulge]` |
