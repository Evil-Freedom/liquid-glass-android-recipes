# Full-bar magnification · 亮暗双主题液态玻璃

This is an opt-in recipe for Android 13+ with hardware acceleration. Scale the **backdrop pass only** around the capsule centre by 1.38×. Invert the input bounds before refraction. Draw controls at native scale, then sample the composed bar for the moving lens. The light preset adds a single rounded optical rim. The dark preset keeps the background clear. The existing demo and its defaults are unchanged.

这套参数来自 Android 17 真机视觉调校。体验者提出方向并逐轮判断效果，AI 辅助实现和整理。下文是通用算法与参数，不依赖特定页面。数值沿用本仓库玻璃库的参数语义，尤其 blur 不能直接换算成系统模糊半径。

## 1. 让整条胶囊放大

底图只采集胶囊下方的内容层，排除导航自身，避免反馈。用 CLEAR、动态更新、采样倍率 1。外框与触控布局维持原尺寸，裁剪为半高圆角。按钮上下留白各 2.5 dp，保留足够的触控热区。宽高变化时重算形状。

```text
Z = 1.38
C = (W/2, H/2)
half = C / Z
shape = roundRect(C - half, C + half, radius = half.y)
clip visible capsule
save canvas
    scale about C by Z
    paint refracting backdrop inside shape
restore canvas even on error
draw controls normally
```

等价的底图采样点为 C + (pixel − C) / Z，再叠加边缘折射。只改倒角会让中间的字保持原大小。若整个控件一起缩放，图标也会变大。几何逆补偿只做一次。底层倒角 7/Z dp，高度 5/Z dp，向内折射，noFold=false，色散 0.035。整条底色为极薄白色 #08FFFFFF。外沿与滑块线宽分别 0.72 和 0.8 dp，无矩形投影。禁止在每个按钮上叠加独立高光。

## 2. 两组材质

以下八位颜色均为 AARRGGBB。渐变自上而下，所有滤镜保持原 alpha。

| Parameter | Light 浅色 | Dark 深色 |
|---|---|---|
| Blur | 0.085 | 0.045 |
| Stop positions | 0, 0.13, 0.86, 1 | 0, 0.23, 0.60, 1 |
| Wash RGB | #FAFBFF | #141629 |
| Stop alpha (hex) | C8, AD, BB, D6 | 30, 66, AA, 38 |
| Lens tint | #0CFFFFFF | #48FFFFFF |
| Selected icon | #4936AE | #B9AFFF |
| Lens RGB gain | 1.06, 1.06, 1.065 | identity |
| Extra rim | one continuous capsule | off |

**浅色**。图标跟随主题。若库的 overLight 会强制盖一层 20% 黑色，在父类主题回调之后单独关闭底层和滑块的 overLight。仅对背景离屏层做亮度补偿，RGB 同乘 0.945 / (1 − dimAmount)，零偏移。在此 CLEAR 配置下 dimAmount 为 0.16，增益为 1.125。若库没有该衰减，不要照搬补偿。避免整体增白导致图标、边沿一起过曝。

**深色**。撤掉浅色离屏矩阵，清空滑块 RenderEffect，停绘额外亮边，恢复深色渐变和弱模糊。浅底看层次，深底看通透度。切换主题时显式重置所有分支，避免残留。

## 3. 浅色的立体边缘

在四周各留 4 dp 的前景层里，用一个 RuntimeShader 覆盖完整胶囊。坐标先换算成像素。令 p 是相对中心的位置，r 是可见高度的一半，s = max(0, W/2 − r)。将 p 投影到水平中轴段 [−s,s]，得到向外的向量 q。下式为独立数学示意，S 为 smoothstep，sat 为截断至 [0,1]。

```text
d = r - length(q)
n = q / max(length(q), 0.001)
t = sat(d / max(1px, 0.235 r))
u = 1 - t
L = dot(n, (-0.53, -0.848))
B = S(-0.2, 0.95, n.y)
specular = 0.78 max(0, 0.79 L u + 0.61 sqrt(1-u²)) ^ 12
bounce = 0.72 B (1 - S(0, 0.20, abs(t-0.23)))
```

用 S(−0.6px, 0.6px, d) 做内外抗锯齿权重。内部高光取 specular + bounce，限制到 0.91，从 t=0.75 到 1 平滑淡出。内侧暗部为 (0.03 + 0.085 × (1 − S(−0.45,0.92,L))) × u²，外侧接触阴影从 0.036 + 0.074 B 在 4 dp 内平滑衰减至零。暗部 RGB 取 (0.18,0.24,0.40)，上覆白色高光，按预乘 alpha 合成。中心不铺灰，外角透明。无硬件加速或 shader 不可用时跳过该层。

## 4. 拖动与观察

滑块采样已经绘好的父条（含图标），排除自己。倒角 12 dp。令 k = smoothstep(0,1,clamp(|水平位移| / max(宽度,1),0,1))，折射高度从 4.5 dp 增至 4.5 × (1 + 0.25 k) dp。松手约 160 ms 回弹。拖动时不要对整条做透明度动画。

观察时让字从两端经过中心，确认背景持续放大、标签保持稳定。在纯白底看上缘是否有黑线，在深色图片上看四角有无矩形残影，来回切换主题检查滑块是否残留亮斑。
