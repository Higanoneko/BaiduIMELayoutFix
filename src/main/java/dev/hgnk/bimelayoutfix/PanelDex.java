package dev.hgnk.bimelayoutfix;

import static dev.hgnk.bimelayoutfix.BaiduIme.HOST;
import static dev.hgnk.bimelayoutfix.BaiduIme.SERVICE;
import static dev.hgnk.bimelayoutfix.DexNames.only;

import org.luckypray.dexkit.DexKitBridge;
import org.luckypray.dexkit.query.FindMethod;
import org.luckypray.dexkit.query.matchers.MethodMatcher;
import org.luckypray.dexkit.result.MethodData;

import java.lang.reflect.Modifier;
import java.util.HashSet;
import java.util.Set;

/** Cross-check Android entry points and call sites, including the plugin's private Glide. */
final class PanelDex {
    private static final String SET_CANDIDATES =
            "Landroid/inputmethodservice/InputMethodService;->setCandidatesView(Landroid/view/View;)V";
    private static final String PLUGIN = "com.miui.inputmethod";
    private static final String COMMIT =
            "(Landroid/view/inputmethod/InputConnection;Landroid/net/Uri;Ljava/lang/String;)Z";
    private static final String INIT =
            "(Landroid/content/Context;Lcom/bumptech/glide/GeneratedAppGlideModule;)V";
    private static final String APPLICATION_INFO =
            "Landroid/content/pm/PackageManager;->getApplicationInfo(Ljava/lang/String;I)Landroid/content/pm/ApplicationInfo;";

    static String candidate(DexKitBridge dex) {
        Set<String> matches = new HashSet<>();
        MethodMatcher creates = MethodMatcher.create().declaredClass(SERVICE)
                .addInvoke(SET_CANDIDATES);
        for (MethodData factory : dex.findMethod(FindMethod.create().matcher(creates))) {
            for (MethodData call : factory.getInvokes()) {
                if (!call.getDescriptor().endsWith("-><init>(Lcom/baidu/input/ImeService;)V")
                        || !call.getClassName().startsWith(HOST)) continue;
                MethodData measure = dex.getMethodData("L" + call.getClassName().replace('.', '/')
                        + ";->onMeasure(II)V");
                if (measure != null && invokes(measure, "Landroid/widget/FrameLayout;->onMeasure(II)V")
                        && invokes(measure, "Landroid/view/View;->setMeasuredDimension(II)V")
                        && invokes(measure, "Landroid/inputmethodservice/InputMethodService;->isFullscreenMode()Z")) {
                    matches.add(call.getClassName());
                }
            }
        }
        return only("candidate frame", matches);
    }

    private static boolean invokes(MethodData method, String descriptor) {
        for (MethodData call : method.getInvokes()) {
            if (call.getDescriptor().equals(descriptor)) return true;
        }
        return false;
    }

    // force a definition lookup: an invoke may reference an implementation in another DEX.
    private static MethodData definition(DexKitBridge dex, MethodData call) {
        MethodData result = dex.getMethodData(call.getDescriptor());
        if (result == null) throw new IllegalStateException("missing plugin method");
        return result;
    }

    static PluginTargets plugin(String apk) {
        System.loadLibrary("dexkit");
        try (DexKitBridge dex = DexKitBridge.create(apk)) {
            dex.setThreadNum(2);
            return plugin(dex);
        }
    }

    private static PluginTargets plugin(DexKitBridge dex) {
        Set<MethodData> producers = new HashSet<>(dex.findMethod(FindMethod.create()
                .searchPackages(PLUGIN).matcher(MethodMatcher.create()
                        .usingStrings(ImageHooks.CAPABILITY))));
        MethodData owner = only("clipboard initialization", producers);
        String manager = owner.getClassName();
        Set<MethodData> capabilities = new HashSet<>(), uri = new HashSet<>(), commits = new HashSet<>();
        for (MethodData call : owner.getInvokes()) {
            if (call.getClassName().startsWith(PLUGIN + ".") && call.getDescriptor()
                    .endsWith("(Landroid/content/Context;Ljava/lang/String;)Z")) {
                MethodData candidate = definition(dex, call);
                if (invokes(candidate, APPLICATION_INFO)) capabilities.add(candidate);
            }
            if (!call.getClassName().equals(manager) || !call.getDescriptor().endsWith("()Z")) continue;
            MethodData candidate = definition(dex, call);
            for (MethodData next : candidate.getInvokes()) {
                if (next.getClassName().equals(manager) && next.getDescriptor().endsWith("()Z")
                        && definition(dex, next).getUsingStrings().contains("getClipItemImgType")) {
                    uri.add(candidate);
                }
            }
        }
        for (MethodData method : dex.getClassData(manager).getMethods()) {
            if (method.getDescriptor().endsWith(COMMIT)
                    && invokes(method, "Landroid/view/inputmethod/InputConnection;->commitContent"
                    + "(Landroid/view/inputmethod/InputContentInfo;ILandroid/os/Bundle;)Z")) commits.add(method);
        }
        MethodData meta = only("capability", capabilities);
        MethodData glide = glide(dex);
        return new PluginTargets(manager, only("URI support", uri).getName(),
                only("file submission", commits).getName(), meta.getClassName(), meta.getName(),
                glide.getClassName(), glide.getName());
    }

    private static MethodData glide(DexKitBridge dex) {
        Set<MethodData> hits = new HashSet<>();
        for (MethodData init : dex.findMethod(FindMethod.create().searchPackages("com.bumptech.glide")
                .matcher(MethodMatcher.create().usingStrings("ManifestParser", "GlideModule")))) {
            if (!Modifier.isStatic(init.getModifiers()) || !init.getDescriptor().endsWith(INIT)) continue;
            // The one-shot wrapper is safe only when the first package-name
            // lookup supplies the manifest read. Reject other initialization shapes.
            boolean packageName = false;
            for (MethodData call : init.getInvokes()) {
                String descriptor = call.getDescriptor();
                if (packageName) {
                    if (descriptor.equals(APPLICATION_INFO)) hits.add(init);
                    break;
                }
                if (descriptor.equals(APPLICATION_INFO)) break;
                packageName = descriptor.equals("Landroid/content/Context;->getPackageName()Ljava/lang/String;");
            }
        }
        return only("Glide manifest", hits);
    }
}
