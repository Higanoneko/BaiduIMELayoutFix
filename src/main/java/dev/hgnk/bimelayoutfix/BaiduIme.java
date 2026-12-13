package dev.hgnk.bimelayoutfix;

import java.util.List;

/** Stable host names shared by DexKit selectors and runtime reflection. */
final class BaiduIme {
    private BaiduIme() {}

    static final String PACKAGE = "com.baidu.input";
    static final String HOST = PACKAGE + ".";
    static final String SERVICE = HOST + "ImeService";
    static final String VIEWS = HOST + "paste.view.";
    static final String CONTENT = VIEWS + "PasteContentView";
    static final String CLIPBOARD = HOST + "clipboard.";
    static final String MANAGER = CLIPBOARD + "manager.BDClipboardManager";
    static final String API = HOST + "inspiration_corpus.api.InspirationCorpusDependency";
    static final String IMPLEMENTATION = HOST + "cocomodule.inspirationcorpus.ImeInspirationCorpusDependencyImpl";
    static final String COCO = "com.baidu.coco.Coco";
    static final String PRIVACY = HOST + "cocomodule.privacy.IPrivacy";
    static final List<String> TEXT_ACTIONS = List.of(
            "AddOneView", "ParticipleView", "PasteAIIntentView", "PasteWechatTimelineNoCollapseView");
}
