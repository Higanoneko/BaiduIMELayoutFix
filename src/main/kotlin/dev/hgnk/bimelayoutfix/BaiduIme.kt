package dev.hgnk.bimelayoutfix

/** Stable names shared by structural DexKit selectors and runtime reflection. */
internal object BaiduIme {
    const val PACKAGE = "com.baidu.input"
    const val HOST = "$PACKAGE."
    const val SERVICE = HOST + "ImeService"
    const val GLASS = HOST + "ime.glass.ImeGlassController"
    const val VIEWS = HOST + "paste.view."
    const val CONTENT = VIEWS + "PasteContentView"
    const val CLIPBOARD = HOST + "clipboard."
    const val MANAGER = CLIPBOARD + "manager.BDClipboardManager"
    const val API = HOST + "inspiration_corpus.api.InspirationCorpusDependency"
    const val IMPLEMENTATION = HOST + "cocomodule.inspirationcorpus.ImeInspirationCorpusDependencyImpl"
    const val COCO = "com.baidu.coco.Coco"
    const val PRIVACY = HOST + "cocomodule.privacy.IPrivacy"
    val TEXT_ACTIONS = listOf("AddOneView", "ParticipleView", "PasteAIIntentView", "PasteWechatTimelineNoCollapseView")
}
