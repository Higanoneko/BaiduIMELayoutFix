# 小米系统面板的图片剪贴板

使用百度输入法标准版时，从全面屏键盘底栏进入小米系统剪贴板。1.1.0 起向该面板声明输入法可处理富内容，1.1.1 修复图片缩略图首次加载时的闪退。百度自带的剪贴板、历史记录和工具栏入口保持原样。不同入口看到的记录可能不同。

## 百度自带的剪贴板

在标准版 13.4.0.13 中，百度工具栏的剪贴板走文字历史。剪贴板回调读取第一项的 `getText()`，`clipboard` 和 `clipboard_recent` 以文本列保存内容，界面从 `ClipboardItemDTO.plainText` 取值，由 `ClipboardItemContentView` 调用 `TextView.setText`。在这条路径上没有找到保存图片、生成缩略图或提交图片的对应逻辑。

因此，原生候选栏可以显示临时的「【图片】」，也可以从系统底栏查看小米保存的图片，但这两项功能都不会在百度的文字历史里增加一张图片。本模块保留这个边界。

## 从小米版确认的差异

对照版本为百度输入法小米版 10.6.125.171、标准版 13.3.10.1 和系统组件 `com.miui.phrase` 5.7.8。

- 小米版在应用清单中声明 `is_support_miui_super_clipboard=true`，并有调用 `InputMethodServiceInjector.showSystemClipBoard` 的路径。标准版缺少该声明。标准版的输入连接代理已能转发 `commitContent`。
- 系统已决定加载输入法底栏时，`InputMethodServiceInjector.addMiuiBottomView` 先调用 `InputMethodModuleManager.loadDex`，随后用插件的类加载器调用 `InputMethodBottomManager.addMiuiBottomView`。这部分代码在输入法进程内执行。
- `MiuiClipboardManager.init` 会先确认框架能处理 URI，再通过 `InputMethodUtil.hasBooleanMetaData` 查询当前输入法的声明，结果保存在 `sIsCurrentImeSupportSuperClipboard`。若等到第一次点击剪贴板才改声明，初始化时缓存的值可能已经生效。

[ClipboardSupport](../src/main/java/dev/hgnk/bimelayoutfix/ClipboardSupport.java) 在原始加载方法成功返回后取得插件类加载器。[ImageHooks](../src/main/java/dev/hgnk/bimelayoutfix/ImageHooks.java) 检查类加载器、URI 支持方法和提交方法签名，再注册 Glide 初始化和能力查询。仅当包名为 `com.baidu.input`、查询键完全匹配且插件可见时直接返回支持。其他查询交还原方法。同一个插件类加载器只注册一次。缺少相关接口时保留原行为，布局处理可单独工作。

## 打开含图片的系统剪贴板时闪退

1.1.0 的四次主进程崩溃都发生在系统面板绑定图片条目时。此前测试覆盖了预览模型选取和模拟输入连接提交，漏测了两者之间的真实缩略图加载。

```text
InputMethodClipboardAdapter.onBindViewHolder
  → loadVideoOrImage
  → com.bumptech.glide.b.c → b.a → b.b
  → a3.d.q
IllegalArgumentException: Unable to find GlideModule implementation
Caused by: ClassNotFoundException: com.baidu.input.talos.naextension.glide.GlideImeVideoModule
```

系统组件在百度进程里运行，拥有独立的类加载器。组件 5.7.8 内置的 Glide 在初始化时根据应用上下文的包名读取清单中的 `GlideModule` 声明。标准版声明了百度专有的 `GlideImeVideoModule`，小米版和底栏组件均未声明它。插件拿到标准版的清单后，用自己的类加载器反射这个类，导致主线程异常退出。纯文本列表通常不触发这次初始化，点开有图片的列表时甚至还没进行图片粘贴。

[ThumbnailManifest.java](../src/main/java/dev/hgnk/bimelayoutfix/ThumbnailManifest.java) 只作用于插件类加载器内经签名检查的 `com.bumptech.glide.b.b(Context, GeneratedAppGlideModule)`。在 5.7.8 中，该方法首次取包名后立即调用 `getApplicationInfo(GET_META_DATA)`。1.1.1 传入一个局部上下文，首次查询指向插件自己的清单，随后恢复为宿主上下文。退出初始化时也会关闭该作用域。无需全局修改 `PackageManager`、删除百度清单项或对 Glide 的异常做全局拦截。

1.2.1 起通过 [DexKit](dexkit.md) 在系统插件中检查清单解析和包名查询的调用顺序，动态解析上述类名与方法名。若系统组件改变初始化顺序或入口签名，仍需重新核实。无法识别初始化入口或百度进程无法查询插件包时，模块不主动开启图片能力。布局修复独立运行。

### 1.2.0 的性能与引用范围

- 仅在插件 Glide 初次创建时提供包装上下文。基对象取自应用上下文，包装对象只多一个开关。插件的缓存配置可能随单例保留这个对象，里面没有输入法服务、窗口、图片和编辑器。初始化异常或提前返回时也会关闭开关。
- 只对目标包的图片能力声明做短路判断。插件可见性查询使用零标志，成功后每个插件只缓存一个布尔值，查询失败可重试。其他元数据继续调用原方法。
- 用弱引用记录已处理的插件类加载器。声明适配安装失败会撤销这一轮 Glide Hook。模块不在缩略图列表绑定、图片解码或请求回调上安装 Hook，也不持有图片缓存。

## 图片经过的步骤

| 环节 | 小米组件 5.7.8 的行为 |
| --- | --- |
| 复制后保存 | `callPhraseToSaveUriAndFileAbsolutePath` 在同意状态、类型、能力等条件满足后，请求系统组件保存 URI 对应的文件。 |
| 加载列表 | `shouldRemoveCurrentElement` 根据是否有非空文本、是否支持富内容及文件可读性处理记录。纯图片可能在这一阶段被排除。 |
| 选取预览 | `InputMethodClipboardAdapter.getImageItemMode` 为本地图片选择可读 URI。具体缩略图由系统面板加载。 |
| 点按粘贴 | 本地文件走系统组件的 URI 获取及授权流程。`commitSingleFileUri` 以原始 MIME 类型构造 `InputContentInfo`，调用当前输入连接的 `commitContent`，传入读权限标志并保留返回结果。 |

此声明还可能影响系统组件支持的其他文件和图文混合条目。系统面板仍按自身设置保存和管理历史。这一入口的适配不读取剪贴板、不复制文件、不写百度数据库，不修改全局包信息、系统服务或文件授权。小米版有专用的 `ClipboardCacheFileProvider`，标准版同后缀的 Provider 属于其他 SDK，本模块不改动它。1.2.0 新增的[候选栏快捷粘贴](quick-paste.md)有单独的条目读取和提交逻辑。

如果复制时系统没有保留文件，事后启用声明无法找回旧图片。原始 URI 已失效、系统组件未获授权或目标编辑器拒绝富内容时，仍可能看不到图片或无法粘贴。不会把文件路径当文字填入编辑器。

## 验证范围

在参考设备的百度标准版主进程内，诊断构建确认了加载顺序和声明命中。1.1.1 本地签名包已在空白编辑器中实际点开右下角的系统剪贴板。弹窗出现后，输入法进程保持不变，关闭面板后布局和上报边界检查通过。用户也确认不再闪退。

[隔离测试](../tests/device/ImageCheck.java) 在独立 Android 进程中加载设备自带的小米插件，使用内存管道生成 3 × 2 的 PNG。只在测试进程内分别模拟有无声明，用本地模拟的文件提供方和输入连接检查以下结果。

- 没有声明时插件过滤纯图片。有声明时保留可读图片，过期 URI 仍被过滤。非空文本和包含文本的混合条目在两种情况下都保留。
- 预览模型选到合成图片的 URI。纯文本模型没有图片地址。
- 载入已安装的百度标准版清单和系统组件的 Glide。修复前可复现相同的 `ClassNotFoundException`。修复后初始化和请求管理器创建成功，并确认读取清单后已恢复为百度应用上下文。
- 模拟首次包查询失败后重试。成功后再检查 1,000 次，插件包没有被重复查询，Glide 返回同一个实例。这项测试没有测量长期堆增长或每帧耗时。
- 接收端拿到原 URI、`image/png` 和读权限标志，能够解码并核对像素。拒绝提交时返回失败。空 URI 或空 MIME 类型不会触发提交。

隔离测试没有读写真实剪贴板，也没有调用系统历史保存接口。真机打开面板时只检查窗口与进程状态，没有采集缩略图像素或点按历史条目。新图片的历史保存、跨进程授权和不同应用的接收结果仍需分别验证。
