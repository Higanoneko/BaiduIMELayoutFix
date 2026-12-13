package dev.hgnk.bimelayoutfix;

import static dev.hgnk.bimelayoutfix.BaiduIme.*;
import static dev.hgnk.bimelayoutfix.DexNames.only;

import org.luckypray.dexkit.DexKitBridge;
import org.luckypray.dexkit.query.FindMethod;
import org.luckypray.dexkit.query.matchers.MethodMatcher;
import org.luckypray.dexkit.result.ClassData;
import org.luckypray.dexkit.result.FieldData;
import org.luckypray.dexkit.result.FieldUsingType;
import org.luckypray.dexkit.result.MethodData;
import org.luckypray.dexkit.result.UsingFieldData;

import java.util.HashSet;
import java.util.Set;

/** Walk the host's paste flow once per APK. Nothing here runs in a draw or clipboard callback. */
final class PasteDex {
    private static final String VIEW_API = VIEWS + "IPasteView";
    private static final String STRING = "Ljava/lang/String;";
    private static final String SET_TEXT = "(" + STRING + ")V";
    private static final String LOOKUP = "(Ljava/lang/Class;)Ljava/lang/Object;";

    private final DexKitBridge dex;

    private PasteDex(DexKitBridge dex) { this.dex = dex; }

    static PasteTargets scan(DexKitBridge bridge) {
        return new PasteDex(bridge).resolve();
    }

    private ClassData type(String name) {
        ClassData result = dex.getClassData(name);
        if (result == null) throw new IllegalStateException("missing " + name);
        return result;
    }

    private MethodData method(String owner, String name, String signature) {
        MethodData result = dex.getMethodData("L" + owner.replace('.', '/') + ";->" + name + signature);
        if (result == null) throw new IllegalStateException("missing " + owner + "." + name);
        return result;
    }

    private static Set<String> names(Iterable<MethodData> methods, String owner, String signature) {
        Set<String> matches = new HashSet<>();
        for (MethodData method : methods) {
            if (method.getClassName().equals(owner) && method.getDescriptor().endsWith(signature)
                    && !method.getName().startsWith("<")) matches.add(method.getName());
        }
        return matches;
    }

    private static Set<String> calls(MethodData method, String owner, String signature) {
        return names(method.getInvokes(), owner, signature);
    }

    private static Set<String> labelFields(MethodData method, FieldUsingType access) {
        Set<String> fields = new HashSet<>();
        for (UsingFieldData usage : method.getUsingFields()) {
            FieldData field = usage.getField();
            if (usage.getUsingType() == access && CONTENT.equals(field.getClassName())
                    && "java.lang.String".equals(field.getTypeName())) fields.add(field.getName());
        }
        return fields;
    }

    private String listener() {
        Set<String> listeners = new HashSet<>();
        FindMethod query = FindMethod.create().searchPackages(CLIPBOARD.substring(0, CLIPBOARD.length() - 1))
                .matcher(MethodMatcher.create().name("onPrimaryClipChanged").paramCount(0));
        for (MethodData candidate : dex.findMethod(query)) {
            String owner = candidate.getClassName();
            if (!owner.startsWith(CLIPBOARD) || owner.indexOf('.', CLIPBOARD.length()) != -1) continue;
            if (calls(candidate, "android.content.ClipboardManager", "()Landroid/content/ClipData;")
                    .contains("getPrimaryClip")
                    && calls(candidate, "android.content.ClipData$Item", "()Ljava/lang/CharSequence;")
                    .contains("getText")
                    && !calls(candidate, MANAGER, "(Ljava/lang/CharSequence;)V").isEmpty()) {
                listeners.add(owner.substring(CLIPBOARD.length()));
            }
        }
        return only("clipboard listener", listeners);
    }

    private PasteTargets resolve() {
        MethodData handler = method(SERVICE + "$MainThreadHandler", "handleMessage",
                "(Landroid/os/Message;)V");
        String read = only("text getter", calls(handler, MANAGER, "()" + STRING));

        // The handler calls an interface method. Follow its implementation to
        // the view contract instead of selecting a random void(String) overload.
        Set<String> dispatches = new HashSet<>();
        for (String name : calls(handler, API, SET_TEXT)) {
            MethodData impl = method(IMPLEMENTATION, name, SET_TEXT);
            if (!calls(impl, VIEW_API, SET_TEXT).isEmpty()
                    && calls(impl, SERVICE, "()Lcom/baidu/input/CandViewWrapper;")
                    .contains("getCandViewWrapper")) dispatches.add(name);
        }
        String dispatch = only("paste dispatch", dispatches);
        String bind = only("view binding", calls(method(IMPLEMENTATION, dispatch, SET_TEXT), VIEW_API, SET_TEXT));
        Set<String> fields = labelFields(method(CONTENT, bind, SET_TEXT), FieldUsingType.Write);
        fields.retainAll(labelFields(method(CONTENT, "onDraw", "(Landroid/graphics/Canvas;)Z"),
                FieldUsingType.Read));
        String label = only("paste label", fields);

        MethodData show = method(SERVICE, "showPaste", "()V");
        String eligible = only("eligibility", calls(show, MANAGER, "()Z"));
        Set<String> times = calls(show, MANAGER, "()J");
        times.retainAll(calls(method(MANAGER, eligible, "()Z"), MANAGER, "()J"));
        String timestamp = only("copy timestamp", times);
        String lookup = only("component lookup", calls(show, COCO, LOOKUP));

        // Only the click handler reads the same text as the delayed dispatch,
        // submits text and dismisses the same manager state as showPaste.
        Set<String> clicks = new HashSet<>();
        Set<String> dismissals = calls(show, MANAGER, "()V");
        for (String name : names(type(CONTENT).getMethods(), CONTENT, "()V")) {
            MethodData action = method(CONTENT, name, "()V");
            if (calls(action, MANAGER, "()" + STRING).contains(read)
                    && !calls(action, MANAGER, SET_TEXT).isEmpty()
                    && !java.util.Collections.disjoint(calls(action, MANAGER, "()V"), dismissals)) {
                clicks.add(name);
            }
        }
        String click = only("click", clicks);
        dismissals.retainAll(calls(method(CONTENT, click, "()V"), MANAGER, "()V"));
        String dismiss = only("dismissal", dismissals);

        Set<String> enabled = names(type(VIEW_API).getMethods(), VIEW_API, "()Z");
        for (String action : TEXT_ACTIONS) {
            String view = VIEWS + action;
            enabled.retainAll(names(type(view).getMethods(), view, "()Z"));
        }
        return new PasteTargets(dispatch, bind, label, click, only("text actions", enabled),
                eligible, timestamp, dismiss, lookup, listener());
    }
}
