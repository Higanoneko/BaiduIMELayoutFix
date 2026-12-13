# 输入法更新后的入口定位

13.4.0.13 更新后，1.2.0 的日志中能同时看到 `Layout hooks installed` 和 `Native quick paste unavailable: NoSuchMethodException`。旧版依赖的候选分发方法 `Wj(String)` 已改名为 `tk(String)`。同一实现中还有三个接收字符串并返回空值的方法，单凭参数和返回值无法确定应该拦截哪一个。

1.2.1 在 LSPosed 提供的目标进程内使用 DexKit 2.3.1。模块分别分析输入法和小米插件的 APK，扫描时不执行两者的业务方法。下表列出实际约束。

| 功能 | 如何确定入口 |
| --- | --- |
| 候选高度 | 在输入法服务中查找调用 `setCandidatesView` 的工厂方法。由新建候选容器的构造函数找到其 `onMeasure`，同时要求父类测量、全屏判断和 `setMeasuredDimension` 调用存在。 |
| 候选分发 | 从 `ImeService$MainThreadHandler.handleMessage` 跟踪依赖接口，确认具体实现同时访问候选栏包装对象并向 `IPasteView` 传递字符串。 |
| 提示文字和点击 | 绑定方法写入且绘制方法读取的字符串字段必须唯一。点击方法须读取相同的剪贴板文本、提交文字并调用与 `showPaste` 共用的关闭方法。 |
| 展示时机 | 取 `showPaste` 与资格判断共用的时间戳读取方法。按监听器中读取剪贴板、提取文字并移交百度管理器的调用定位变更通知。 |
| 系统图片能力 | 在插件中查找 `is_support_miui_super_clipboard` 的使用位置，确认查询应用信息、框架 URI 支持及 `commitContent` 的调用。 |
| Glide | 只分析小米插件内的清单解析入口。检查模块字符串、静态方法签名及取包名后紧接着查询应用信息的顺序。加载时再确认类加载器。 |

具体实现见 [PasteDex](../src/main/kotlin/dev/hgnk/bimelayoutfix/PasteDex.kt)、[PanelDex](../src/main/kotlin/dev/hgnk/bimelayoutfix/PanelDex.kt) 和 [TargetStore](../src/main/kotlin/dev/hgnk/bimelayoutfix/TargetStore.kt)。

## 磨砂入口的例外

13.4 的磨砂处理在首次绘制前就会清空图标。为了让首次打开键盘也受保护，[GlassHook](../src/main/kotlin/dev/hgnk/bimelayoutfix/GlassHook.kt) 在已知的控制器中同步匹配唯一静态签名，避免等待后台扫描或在主线程扫描 APK。方法改名不影响匹配。控制器类名、参数类型或系统插件资源名变化时需要重新检查。[匹配测试](../src/test/kotlin/dev/hgnk/bimelayoutfix/GlassHookTest.kt) 覆盖改名、相似方法、缺失和歧义。

1.3.1 另外匹配 `Drawable (View, CornerRadii, boolean, boolean, int)` 这一唯一静态方法。两条磨砂刷新路径都把实际夜间标志作为第一个布尔值传入。仅当第一个参数是标记为 `com.baidu.input.ime.glass.carrier` 的视图且方法返回 Drawable 时启用配色校正。[工厂测试](../src/test/kotlin/com/baidu/input/ime/glass/GlassFactoryTest.kt) 检查改名、相似签名和歧义。若入口失配，仍保留 1.3.0 的图标恢复功能。

## 启动与缓存

- 百度端在后台共享一次扫描。第一次测量若先于扫描完成，临时观察 Android 交给当前输入法的候选视图。匹配到对应容器后撤销临时观察。快捷粘贴若先触发，只在原编辑器仍活跃且未超过两秒时重新交给宿主判断。
- 小米端在输入法服务创建时预热。框架加载插件时以实际 APK 路径为准，必须在插件初始化前完成定位。若预热未完成，首次加载可能等待这一步。
- 输入法私有 `code_cache` 下保存三个以 `dev.hgnk.bimelayoutfix-` 开头的小文件。文件中只有缓存格式版本、APK 路径、大小、修改时间和入口名称。两个 APK 单独判断是否更新。首次安装、清除缓存或文件变化时重新查找。修改定位规则时应同步更新缓存格式版本。
- 命中有效缓存后不创建 DexKit 扫描实例。扫描结束立即关闭实例。按键、重绘、剪贴板变更和逐张缩略图处理均无 DEX 扫描。

## 范围和回归

模块仍依赖输入法服务、候选接口、组件分包和系统插件加载方式等特征。没有匹配或匹配到多个候选时，不猜测对应的混淆名。各功能独立处理失配，布局保留受视图层级约束的生命周期回退。Android 的 `onComputeInsets`、`setMeasuredDimension` 和小米框架提供的 `loadDex` 等明确入口仍按签名使用。语义变化需要重新比对样本。

构建发布版后在兼容设备执行下列检查。脚本在独立进程读取已安装 APK，第二次解析还会检查临时缓存文件是否被重写。随后切换到[自建 DEX 样本](../tests/renamed_dex.py)，在保留缓存的情况下替换十个快捷粘贴名称、加入无关方法、移除布局代码，检查能否重新定位且各项互不影响。样本仅供静态分析，不进入可执行类路径。

```sh
./gradlew test lintDebug lintRelease assembleRelease
python tests/run_dex_checks.py -s SERIAL
python tests/run_device_checks.py -s SERIAL --images
```

在标准版 13.4.0.13 和小米插件 5.7.8 上，隔离检查定位到上述各组入口。1.2.2 增加缓存损坏检查。在测试目录保留正确的插件 APK 标识并清空 Glide 初始化方法名后，下一次解析会只更新插件缓存。已知标准版 13.4.0.13 的回归命令可加 `--expect-dispatch tk`。该名称仅用于测试。

1.2.1 的真实输入法进程测试用合成图像条目验证了百度候选栏显示「【图片】」并向模拟接收端发出一次粘贴请求。测试没有读取真实相册图片。旧版 13.3.10.1 的方法名也有反射回归用例，未在该旧 APK 上重跑本次完整扫描。
