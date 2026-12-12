# BaiduIMELayoutFix

修复百度输入法标准版在 MIUI / HyperOS 启用「全面屏键盘优化」后的候选栏错位、手势提示线下方多余留白，以及反复开关底栏后可用区域缩小的问题。

本项目是独立的 LSPosed 模块，也可作为 HyperClipFix 适配百度输入法的参考实现。模块只处理 `com.baidu.input` 主进程中的视图布局。它不启用系统底栏，不访问剪贴板、输入内容或网络，不申请 Android 权限。

[适配原理与局限](docs/layout.md) · [HyperClipFix Issue 草稿](docs/hyperclipfix-issue.md) · [布局判断](src/main/java/dev/hgnk/bimelayoutfix/LayoutRules.java) · [测试用例](src/test/java/dev/hgnk/bimelayoutfix/LayoutRulesTest.java)

## 使用条件

| 项目 | 要求 |
| --- | --- |
| 模块 | `dev.hgnk.bimelayoutfix`，1.0.1（3） |
| 框架 | 支持 libxposed API 102 的 LSPosed 环境 |
| 目标 | 百度输入法标准版 `com.baidu.input`，仅此一个作用域 |
| 系统 | 最低 Android 13，系统需提供 `miui_bottom_area` 且已能显示系统底栏 |

已验证的参考环境为 HyperOS 4.0.36.0、Android 17、系统底栏组件 5.7.8、百度输入法标准版 13.3.10.1。小米版 10.6.125.171 仅用于对照。其他 ROM 和输入法版本可能改变内部类名或布局结构。

## 安装与迁移

1. 确认系统底栏已经可用。保留负责启用该功能的原有方案。若有其他模块也会修改百度候选栏或底栏布局，请避免同时启用两套布局修正。
2. 安装已签名的 APK，在 LSPosed 中启用 **BaiduIMELayoutFix**，作用域仅选百度输入法标准版。
3. 重新启动百度输入法进程。可以先切换至其他输入法，停止标准版进程后再切回。手势提示线可按个人习惯显示或隐藏。

从 1.0.0 迁移时，Android 会把新包识别为独立应用。请先停用旧的「百度输入法全面屏布局修复」，再启用新版。无需卸载旧包或清除输入法数据。回退时停用新版，按需重新启用旧版并重启输入法进程。

## 构建

在本目录使用 JDK 21 和 Android SDK 37，配置 `ANDROID_HOME` 或在本地的 `local.properties` 指定 SDK 路径。Gradle Wrapper 和依赖版本已固定，首次构建需要下载依赖。

```sh
./gradlew testDebugUnitTest lintDebug lintRelease assembleDebug assembleRelease
```

Windows PowerShell 下运行 `.\gradlew.bat testDebugUnitTest lintDebug lintRelease assembleDebug assembleRelease`。若在 Linux 或 macOS 解压后脚本缺少执行权限，可先运行 `chmod +x gradlew`。

- 调试包位于 `build/outputs/apk/debug/`，由 Android 调试密钥签名。
- 发布构建默认生成 `build/outputs/apk/release/BaiduIMELayoutFix-release-unsigned.apk`。对外分发前请使用自己的发布密钥签名。源码中不包含签名密钥或密码。

## 验证

有 Python 3 的环境可运行离线测试。数据来自模拟视图树，无需连接设备。

```sh
python -m unittest discover -s tests -v
```

真机检查需要 ADB。在空白输入框中调出标准版键盘，等动画结束后运行下列命令。多台设备时追加 `-s SERIAL`。

```sh
python tests/check_layout.py
python tests/check_layout.py --check-insets
```

第一条检查候选区、按键、系统底栏与窗口是否贴齐。第二条还比较候选内容的实际顶部和系统收到的内容、可见区域上沿。正的 `extra_content_top` 或 `extra_visible_top` 表示系统上报边界高于可见内容，单位为 px。误差容许 1 px。

`--check-insets` 仅适用于已知视图层级的标准版竖屏停靠键盘。视图和窗口信息分两次读取，切换动画中的结果需要复核。小米版对照使用 `--xiaomi`，优化关闭或横屏底栏隐藏时使用 `--bar-hidden`。两者均不配合 `--check-insets` 使用。脚本只输出布局和边界数据，无需提交完整的系统转储。

## 版本与验证范围

- **1.0.1** 使用新包名，整理 Hook 入口和独立工程，补充面板切换测试与顶部边界检查。沿用 1.0.0 的运行时布局判断。新包完成构建和离线验证，尚未在设备上重新安装测试。
- **1.0.0** 在上述参考环境验证了普通键盘、拼音候选、数字及多行输入、手势提示线开关、横竖屏切换和三轮底栏开关。另在「灵感语录」面板核对过布局和输入连接状态。未穷尽第三方皮肤、手动高度和冷启动时序。

## 许可证

本项目采用 [GPL-3.0-or-later](LICENSE)。Gradle Wrapper 保留其原有许可声明。仓库不包含百度输入法、HyperClipFix 或系统组件的安装包及反编译源码。
