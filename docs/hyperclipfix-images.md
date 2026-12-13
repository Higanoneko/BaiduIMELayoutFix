# 适配建议：百度输入法标准版的系统剪贴板图片预览

HyperClipFix 2.0.13 已有图片保存和预览相关处理。想补充一个我在适配百度输入法时遇到的 Glide 初始化问题，供排查兼容性时参考。

欢迎直接将 [BaiduIMELayoutFix 的图片适配代码](https://github.com/Higanoneko/BaiduIMELayoutFix/blob/8586d353ede0bed3f0062118f286984139e7dc02/src/main/java/dev/hgnk/bimelayoutfix/ImageHooks.java) 合入 HyperClipFix。我的原创实现按 [WTFPL 第 2 版](https://github.com/Higanoneko/BaiduIMELayoutFix/blob/main/LICENSE) 授权，可以复制、修改和再分发，无需另行授权或署名。第三方组件按各自许可使用。

环境为 HyperOS 4.0.36.0、Android 17、系统组件 `com.miui.phrase` 5.7.8、百度输入法标准版 13.3.10.1，小米版 10.6.125.171 用于对照。

我在独立适配模块里尝试给标准版补齐小米版的 `is_support_miui_super_clipboard` 声明。系统面板能走图片条目的处理路径了，但如果列表里有图片，点击右下角剪贴板就会导致输入法主进程闪退。连续四次崩溃都指向同一个调用链。

```text
InputMethodClipboardAdapter.onBindViewHolder → loadVideoOrImage
com.bumptech.glide.b.c → b.a → b.b → a3.d.q
IllegalArgumentException: Unable to find GlideModule implementation
Caused by: ClassNotFoundException: com.baidu.input.talos.naextension.glide.GlideImeVideoModule
```

小米底栏插件运行在输入法进程里，使用独立的类加载器。插件内置的 Glide 初始化时读取了标准版百度输入法的清单，发现其中声明了百度专有的 `GlideImeVideoModule`，却无法从插件类加载器中加载这个类。小米版没有这条声明。

我这边的处理是把插件 Glide 初始化时的清单查询限定到 `com.miui.phrase` 自身。5.7.8 中对应的入口是 `com.bumptech.glide.b.b(Context, GeneratedAppGlideModule)`。该方法第一次取包名用于紧接着的 `getApplicationInfo(GET_META_DATA)` 查询，所以可以只给这次初始化传入局部上下文，查询后立即恢复。百度自身的 Glide、系统文件授权、历史记录和粘贴流程均保持原样。

在同一设备上重新打开含图片的系统剪贴板后，面板能正常打开，输入法进程保持不变。隔离测试也从原来的同一异常变为成功创建 Glide 请求管理器。建议回归时覆盖冷启动后第一次打开图片列表，并针对插件版本核对混淆名与调用顺序。

以上闪退复现于独立适配模块 1.1.0，已在 1.1.1 中修复。没有证据表明 HyperClipFix 2.0.13 也触发了同一异常。
