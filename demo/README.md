# Glass Settings · 原生液态玻璃底栏

[Android view setup](app/src/main/java/MainActivity.kt) · [Material preset](../reference/nav/NavGlassBarFrozen.kt) · [Measured motion](../docs/CAPSULE-1TO1.md)

A runnable Android sample with five tabs, a scrollable settings mock and a refraction grid. The rows are illustrations. They never read or change device settings.

## AI-assisted development · AI 辅助开发

The project owner set the visual goals, reviewed the results, and directed revisions. AI tools tuned the parameters, wrote the demo integration, ran tests, and prepared the documentation. The native glass tab bar and its gestures come from [Liquid-Glass-Android](https://github.com/QWEA0/Liquid-Glass-Android).

项目负责人确定视觉目标、体验效果并指挥迭代。AI 负责具体调参、示例接入、排障、测试和文档整理。原生玻璃标签栏和手势来自上游库。详见[开发分工](../README.md#how-we-used-ai)和[第三方署名](../NOTICE.md)。

## Build & run

Clone the **whole repository**. Open its `demo` directory in Android Studio, use JDK 17 and Android SDK Platform 35 with Build Tools 34.0.0, then run the app on API 26+. For the reference optical path use API 33 or newer with hardware acceleration. Gradle needs network access on the first build. Set ANDROID_HOME or use Android Studio's local.properties.

```sh
git clone https://github.com/Evil-Freedom/liquid-glass-android-recipes.git
cd liquid-glass-android-recipes/demo
./gradlew :app:assembleDebug
adb -s SERIAL install -r app/build/outputs/apk/debug/app-debug.apk
adb -s SERIAL shell am start -n dev.example.glassdemo/.MainActivity
```

On Windows use `.\gradlew.bat :app:assembleDebug`. Replace SERIAL with the target from `adb devices`. To remove this sample use `adb -s SERIAL uninstall dev.example.glassdemo`.

## 操作与验证

1. 从仓库完整克隆，打开 demo 目录。构建会直接读取同一仓库的 `reference/nav`，无需原应用、私服、登录或其他素材包。
2. 依次点击网络、蓝牙、显示、声音、设置，标题和第一组列表应同步更新。按住选中胶囊跨多列拖动，松手检查吸附。行内容为静态示例。
3. 点击右上角「折射网格」，上下滚动背景，再把玻璃滴拖过图标。分别观察外栏边缘的网格位移和内层图标折射。点击「返回预览」恢复列表。
4. API 34 模拟器在 780×1688、320 dpi 下验证了五项切换、跨栏拖动和网格滚动。底栏实测 716×130 px。测试内容和图标经过替换，未验证与其他设备逐像素相同。

## 移植要点

- 在同一个 FrameLayout 下放内容层和外层容器。栏使用 WRAP_CONTENT，容器左右各 12dp、底部 20dp，内部四边 4dp。系统栏和刘海安全距离只计算一次。
- 外栏以独立的内容层为 backdropSource。保留内置玻璃滴默认的父栏采样，透明标签行之外也需要已绘制的玻璃面。避免将包含玻璃自身的根容器作为显式采样源。
- 保留 scale = 1f 的材质预设，交给 AAR 处理按压、拖动、380ms 切换和最大 22% 形变。不要额外叠加 CSS 指示器或通用弹簧。
- 首次布局后同步 selectedIndex。业务路由回写时按真实选中项去重，避免回调循环。示例不包含 WebView。若移植到 WebView，参考[上游说明](https://github.com/QWEA0/Liquid-Glass-Android#readme)，v2.0.11 应给独立视口启用硬件层，采样其外层内容容器。
- 本示例使用修改版 v2.0.11，移除了原生 .so 并添加采样日志。API 26–32 使用 BOX_BLUR，关闭相关原生色散与色差路径。该分支未在此次模拟器测试中覆盖。私有 droplet 字段属于版本相关实现，升级或启用混淆前应复测。
- 依赖 [MIT 许可](app/libs/LICENSE.txt) · [上游版本](https://github.com/QWEA0/Liquid-Glass-Android/tree/v2.0.11) · [Gradle 许可](gradle/LICENSE.txt)

`liquidglass-fork.aar` SHA-256
```
9fd2788da086213a52de906aa616735164e1a7192c427d66a784c117bec1de6c
```
