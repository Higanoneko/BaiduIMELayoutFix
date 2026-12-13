# 开发与测试

模块使用 AGP 内置的 Kotlin 支持，编译器与标准库均为 2.4.21，JVM 目标版本为 17。入口类和 LSPosed 作用域保持不变。Java 测试通过编译后的接口调用模块，Python 脚本负责设备验证。框架回调负责取得输入、执行变更和释放资源，布局计算和候选选择可以单独运行。

## 从哪一层开始改

| 要改的行为 | 入口 | 需要保留的约束 |
| --- | --- | --- |
| 进程和功能安装 | [BaiduLayout](../src/main/kotlin/dev/hgnk/bimelayoutfix/BaiduLayout.kt)、[BaiduIme](../src/main/kotlin/dev/hgnk/bimelayoutfix/BaiduIme.kt) | 检查主进程、首包和系统底栏资源。这里集中放稳定的宿主名称。 |
| 按键、候选区和底栏位置 | [LayoutHooks](../src/main/kotlin/dev/hgnk/bimelayoutfix/LayoutHooks.kt) → [LayoutRules](../src/main/kotlin/dev/hgnk/bimelayoutfix/LayoutRules.kt) | 使用本次测量结果，保留百度的触摸区和边界上报。 |
| 手势区、窗口和高度分配 | [GestureBar](../src/main/kotlin/dev/hgnk/bimelayoutfix/GestureBar.kt)、[PanelSpace](../src/main/kotlin/dev/hgnk/bimelayoutfix/PanelSpace.kt) | 仅还原模块接管的窗口和布局参数。 |
| 磨砂皮肤下的左右按钮 | [GlassHook](../src/main/kotlin/dev/hgnk/bimelayoutfix/GlassHook.kt)、[GlassButtons](../src/main/kotlin/dev/hgnk/bimelayoutfix/GlassButtons.kt)、[GlassTint](../src/main/kotlin/dev/hgnk/bimelayoutfix/GlassTint.kt) | 分开处理图标丢失和主题错色。只在磨砂层激活时纠正反色，退出时检查颜色归属。 |
| 插件加载、图片预览 | [ClipboardSupport](../src/main/kotlin/dev/hgnk/bimelayoutfix/ClipboardSupport.kt) → [ImageHooks](../src/main/kotlin/dev/hgnk/bimelayoutfix/ImageHooks.kt) → [ThumbnailManifest](../src/main/kotlin/dev/hgnk/bimelayoutfix/ThumbnailManifest.kt) | 先处理插件自己的 Glide，再声明能力。按插件类加载器区分，保持弱引用。 |
| 剪贴板候选内容和有效期 | [PasteOffer](../src/main/kotlin/dev/hgnk/bimelayoutfix/PasteOffer.kt)、[PasteTime](../src/main/kotlin/dev/hgnk/bimelayoutfix/PasteTime.kt) | 显式传入时间。按条目分类，避免保留原始剪贴板、URI 和输入连接。 |
| 候选显示、关闭、点击 | [QuickPaste](../src/main/kotlin/dev/hgnk/bimelayoutfix/QuickPaste.kt) → [PasteSession](../src/main/kotlin/dev/hgnk/bimelayoutfix/PasteSession.kt) → [PasteState](../src/main/kotlin/dev/hgnk/bimelayoutfix/PasteState.kt) | 只在允许的回调中读取，视图与反射细节在 [PasteBindings](../src/main/kotlin/dev/hgnk/bimelayoutfix/PasteBindings.kt)。 |
| 输入法或插件升级 | [PasteDex](../src/main/kotlin/dev/hgnk/bimelayoutfix/PasteDex.kt)、[PanelDex](../src/main/kotlin/dev/hgnk/bimelayoutfix/PanelDex.kt)、[DexNames](../src/main/kotlin/dev/hgnk/bimelayoutfix/DexNames.kt) | 从调用关系找唯一目标，遇到歧义停止该项适配。缓存和线程由 [TargetStore](../src/main/kotlin/dev/hgnk/bimelayoutfix/TargetStore.kt) 管理。 |

### 候选栏的一次更新

1. 百度的 `showPaste` 先完成宿主设置和模式判断。进入允许展示的分支后，`PasteSession` 再检查隐私同意、编辑器和剪贴板描述。
2. `PasteState.refresh` 接受描述、编辑器、时间和一个按需加载的函数。同一条有效候选直接复用。遇到已关闭的内容时只保留时间戳，拦住延迟到达的旧文字。仅新出现的富内容需要调用加载函数。
3. `PasteSession` 比较前后两个预览的对象身份，按需清空旧视图、取消定时器或安排超时。普通绘制、分发与绑定只读当前状态。
4. `PasteBindings` 用弱引用跟踪已绑定的视图。相同文字的不同对象代表不同复制事件。点按时再次校验编辑器、时间和类型，通过后向当前输入连接发出一次粘贴请求。

### 修改 Hook

- [HookGuard](../src/main/kotlin/dev/hgnk/bimelayoutfix/HookGuard.kt) 的 `optional` 和 `guarded` 只包住模块自身的操作。宿主的 `chain.proceed()` 保持原来的返回值和异常，退出时需要的清理放在 `finally` 中。
- 同一功能里相互依赖的入口放进 [HookBatch](../src/main/kotlin/dev/hgnk/bimelayoutfix/HookBatch.kt)。先注册保护逻辑，最后开启对应能力。若某个入口注册失败，已经成功的按逆序撤回。回滚表只存在于安装阶段。
- 可以独立失败的功能分别安装。候选视图和快捷粘贴的临时观察只负责等待首次定位，长期 Hook 不持有启动阶段的回滚表。
- 新的混淆名称只放在测试样本中。升级适配先检查[定位条件](dexkit.md)，必要时更新缓存格式版本，并用[改名样本](../tests/renamed_dex.py)复核。
- 日志仅保留功能、耗时或异常类别。使用合成样本调试，避免把真实输入、剪贴板、设备标识或截图加入源码。

## 构建

在工程根目录使用 JDK 21 和 Android SDK 37，配置 `ANDROID_HOME` 或在本地的 `local.properties` 指定 SDK 路径。Gradle Wrapper 和依赖版本已固定，首次构建需要下载依赖。

```sh
./gradlew test lintDebug lintRelease assembleDebug assembleRelease sourceZip
```

Windows PowerShell 下运行 `.\gradlew.bat test lintDebug lintRelease assembleDebug assembleRelease sourceZip`。若在 Linux 或 macOS 解压后脚本缺少执行权限，可先运行 `chmod +x gradlew`。

- 调试包位于 `build/outputs/apk/debug/`，由 Android 调试密钥签名。
- 发布构建默认生成 `build/outputs/apk/release/BaiduIMELayoutFix-release-unsigned.apk`。对外分发前请使用自己的发布密钥签名。源码中不包含签名密钥或密码。
- `sourceZip` 在 `build/distributions/` 生成带版本号的独立源码包。新增文件类型时同步检查任务里的收录规则。

## 离线验证

Gradle 的 `test` 覆盖布局算式、13.3 和 13.4 的分发签名、缓存标识、声明作用范围及分组撤销。Python 用模拟视图树检查坐标和边界。两者都可离线运行。

```sh
python -m unittest discover -s tests -v
```

## 界面验证

真机检查需要 ADB。在空白输入框中调出标准版键盘，等动画结束后运行下列命令。多台设备时追加 `-s SERIAL`。

```sh
python tests/check_layout.py
python tests/check_layout.py --check-insets
```

第一条检查候选区、按键、系统底栏与窗口是否贴齐。第二条还比较候选内容的实际顶部和系统收到的内容、可见区域上沿。正的 `extra_content_top` 或 `extra_visible_top` 表示系统上报边界高于可见内容，单位为 px。误差容许 1 px。

`--check-insets` 仅适用于已知视图层级的标准版竖屏停靠键盘。若系统提供窗口坐标，`screen_y` 会给出候选内容上沿、按键区上沿、底栏上沿和底栏下沿在屏幕上的位置。输入前后可比较这四个数值。视图和窗口信息分两次读取，若 `window_height_delta` 非零，请在布局稳定后复测。单次检查无法排除一帧的闪跳，详见[逐帧验证](layout.md#首次输入时的单帧上移)。

小米版对照使用 `--xiaomi`，优化关闭或横屏底栏隐藏时使用 `--bar-hidden`。两者均不配合 `--check-insets` 使用。脚本只输出布局和边界数据，无需提交完整的系统转储。

## 独立进程验证

在兼容的 HyperOS 设备上检查 Android 视图、候选状态、图片模型和 APK 定位。需要 Python 3.9 以上、JDK 21、`ANDROID_HOME`、SDK 37 和 ADB。将 `SERIAL` 替换为测试设备序列号。

```sh
python tests/run_device_checks.py -s SERIAL
python tests/run_device_checks.py -s SERIAL --images
python tests/run_dex_checks.py -s SERIAL
```

两个脚本都需要先运行 `assembleRelease`。[测试编译器](../tests/release_build.py) 以发布版的 Kotlin 类为编译依赖。脚本将未签名模块 APK 和测试 JAR 临时上传到设备，在独立进程中使用 APK 内的代码和 Kotlin 运行库。结束后清理测试文件，不安装应用、不操作界面、不调用真实剪贴板。

`run_device_checks.py` 使用真实 Android 视图检查布局和[磨砂图标恢复](../tests/device/GlassCheck.java)。`--images` 在独立进程中调用系统插件 5.7.8 的配色方法，验证[深浅色切换](../tests/device/GlassNightCheck.java)，再检查 Glide 初始化和合成图片，详见[验证范围](clipboard.md#验证范围)。`run_dex_checks.py` 检查标准版与系统插件的实际调用链和缓存复用。

在已知的标准版 13.4.0.13 上，可用 `python tests/run_dex_checks.py -s SERIAL --expect-dispatch tk` 对照分发入口。检查还会在独立目录里清空插件缓存的一项，确认只修复插件缓存，然后切换到十个目标均改名的合成 APK。其他版本省略这个参数。

## 交付前检查

- 确认 [build.gradle](../build.gradle) 的名称、版本号与[更新记录](../CHANGELOG.md)一致。对照 APK 中的 `META-INF/xposed`，只保留百度标准版作用域。
- 先运行离线和隔离检查。更换手机上的模块后，另行在空白测试框核对冷启动、换肤、调高、首按、切换中英文、「灵感语录」往返、手势提示线和底栏开关。
- 图片路径分别核对原生候选的展示与关闭、系统剪贴板的缩略图与接收方粘贴。隔离测试不能证明真实应用会接受文件。
- 源码归档只收录工程文件、Gradle Wrapper、源码、文档、许可证和测试。签名密钥、私有诊断记录、分析用 APK 及构建目录留在本地。
