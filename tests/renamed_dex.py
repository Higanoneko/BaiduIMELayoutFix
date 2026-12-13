"""An isolated DEX fixture with unrelated methods and arbitrary paste names.

Only the module's DEX scanner opens the fixture. It is never on the executable
classpath and the Android calls below are never run.
"""
from pathlib import Path


def write_fixture(root: Path):
    def make(name, body):
        package, _, _ = name.rpartition(".")
        src = root / (name.replace(".", "/") + ".java")
        src.parent.mkdir(exist_ok=True, parents=True)
        src.write_text(f"package {package};\npublic {body}", encoding="utf-8")

    host = "com.baidu.input."
    manager = host + "clipboard.manager.BDClipboardManager"
    api = host + "inspiration_corpus.api.InspirationCorpusDependency"
    view = host + "paste.view."
    make("com.baidu.coco.Coco", "class Coco { public static Object component31(Class<?> key){return null;} }")
    make(host + "CandViewWrapper", "class CandViewWrapper {}")
    make(api, "interface InspirationCorpusDependency { void forward87(String s); void noise(String s); }")
    make(host + "cocomodule.inspirationcorpus.ImeInspirationCorpusDependencyImpl", """
    class ImeInspirationCorpusDependencyImpl implements """ + api + """ {
     com.baidu.input.ImeService ime;
     com.baidu.input.paste.view.IPasteView view;
     public void noise(String s){ ime.getCandViewWrapper(); }
     public void forward87(String s){ime.getCandViewWrapper();view.bind74(s);}
    }""")
    make(manager, """class BDClipboardManager {
     public void textInput(CharSequence text){}
     public void putText(String s){}
     public String previousText(){return "";}
     public long time16(){return 1;}
     public long noiseTime(){return 0;}
     public boolean allowed62(){return time16()>0;}
     public void dismiss94(){}
    }""")
    make(host + "ImeService", """class ImeService {
     com.baidu.input.clipboard.manager.BDClipboardManager manager;
     public CandViewWrapper getCandViewWrapper(){return null;}
     public void showPaste(){
      com.baidu.coco.Coco.component31(String.class);
      if (manager.allowed62()){ manager.time16(); manager.dismiss94(); } else manager.noiseTime();
     }
     public static class MainThreadHandler {
      com.baidu.input.clipboard.manager.BDClipboardManager manager;
      com.baidu.input.inspiration_corpus.api.InspirationCorpusDependency api;
      public void handleMessage(android.os.Message msg){
        api.noise("decoy");
        api.forward87(manager.previousText());
      }
     }
    }""")
    make(view + "IPasteView", "interface IPasteView {void bind74(String s); boolean accept12();boolean unrelated();}")
    make(view + "PasteContentView", """class PasteContentView {
     com.baidu.input.clipboard.manager.BDClipboardManager mgr;
     public String caption91,unused;
     public void bind74(String s){ caption91=s; unused=s; }
     public boolean onDraw(android.graphics.Canvas c){return caption91!=null;}
     public void clicked47(){mgr.putText(mgr.previousText());mgr.dismiss94();}
     public void decoy(){mgr.previousText();}
    }""")
    for n in ["ParticipleView", "AddOneView", "PasteAIIntentView", "PasteWechatTimelineNoCollapseView"]:
        make(view + n, "class " + n + " { public boolean accept12(){return false;} public void bind74(String s){} }")
    make(host + "clipboard.Observer56", """class Observer56 {
     android.content.ClipboardManager clipboard;
     com.baidu.input.clipboard.manager.BDClipboardManager manager;
     public void onPrimaryClipChanged(){manager.textInput(clipboard.getPrimaryClip().getItemAt(0).getText());}
    }""")
