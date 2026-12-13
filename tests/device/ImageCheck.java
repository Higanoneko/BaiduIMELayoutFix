package dev.hgnk.bimelayoutfix;

import android.content.ContentProvider;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.content.ContextWrapper;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.os.Bundle;
import android.os.ParcelFileDescriptor;
import android.view.View;
import android.view.inputmethod.BaseInputConnection;
import android.view.inputmethod.InputConnection;
import android.view.inputmethod.InputContentInfo;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Field;
import java.lang.reflect.Method;

/** Run only in a disposable test process. No ClipboardManager, saved clips or live editor. */
final class ImageCheck {
    static final Uri IMAGE = Uri.parse("content://dev.hgnk.bime.fixture/green.png");

    // Direct, in-process resolver. Can never resolve an actual device URI.
    static final class Pictures extends ContentProvider {
        @Override public boolean onCreate() { return true; }
        @Override public String getType(Uri uri) { return "image/png"; }
        @Override public Cursor query(Uri uri, String[] p, String s, String[] a, String o) {
            throw new UnsupportedOperationException();
        }
        @Override public Uri insert(Uri uri, ContentValues v) { throw new UnsupportedOperationException(); }
        @Override public int update(Uri uri, ContentValues v, String s, String[] a) {
            throw new UnsupportedOperationException();
        }
        @Override public int delete(Uri uri, String s, String[] a) { throw new UnsupportedOperationException(); }

        @Override public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
            if (!IMAGE.equals(uri) || !"r".equals(mode)) throw new FileNotFoundException();
            try {
                ParcelFileDescriptor[] pipe = ParcelFileDescriptor.createPipe();
                try (var output = new ParcelFileDescriptor.AutoCloseOutputStream(pipe[1])) {
                    Bitmap bitmap = Bitmap.createBitmap(3, 2, Bitmap.Config.ARGB_8888);
                    bitmap.eraseColor(0xff00cc33);
                    if (!bitmap.compress(Bitmap.CompressFormat.PNG, 100, output)) throw new AssertionError();
                }
                return pipe[0];
            } catch (IOException e) {
                throw new AssertionError(e);
            }
        }
    }

    static final class Receiver extends BaseInputConnection {
        boolean accept;
        int calls;
        final Context ctx;
        Receiver(Context ctx) {
            super(new View(ctx), true);
            this.ctx = ctx;
        }

        @Override public boolean commitContent(InputContentInfo info, int flags, Bundle opts) {
            calls++;
            check(IMAGE.equals(info.getContentUri()), "URI");
            check(info.getDescription().hasMimeType("image/png"), "MIME");
            check(flags == InputConnection.INPUT_CONTENT_GRANT_READ_URI_PERMISSION, "grant");
            if (!accept) return false;
            try (InputStream in = ctx.getContentResolver().openInputStream(info.getContentUri())) {
                Bitmap bmp = BitmapFactory.decodeStream(in);
                check(bmp != null && bmp.getWidth() == 3 && bmp.getHeight() == 2
                        && bmp.getPixel(1, 1) == 0xff00cc33, "pixel");
            } catch (IOException ex) {
                throw new AssertionError(ex);
            }
            return true;
        }
    }

    static void check(boolean ok, String name) {
        if (!ok) throw new AssertionError(name);
    }

    // The image binding path calls the plugin's own Glide before decoding.
    // Give it the installed host's real manifest, without executing the host APK.
    private static void checkThumbnailLoader(Context base, ClassLoader plugin) throws Exception {
        // app_process does not create an Application to receive Glide's component callbacks.
        Context manifest = base.createPackageContext("com.baidu.input", 0);
        Context host = new android.app.Application() {
            { attachBaseContext(manifest); }
            @Override public Context getApplicationContext() { return this; }
        };
        var visibility = new ThumbnailManifest.Visibility(false);
        try (ThumbnailManifest earlyExit = new ThumbnailManifest(host)) {
            earlyExit.close();
            check(earlyExit.getApplicationContext() == host, "early exit restores application");
            check(host.getPackageName().equals(earlyExit.getPackageName()), "early exit restores package");
        }
        Context firstFailure = new ContextWrapper(host) {
            @Override public android.content.pm.PackageManager getPackageManager() {
                throw new IllegalStateException("synthetic failure");
            }
        };
        try {
            visibility.check(firstFailure);
            throw new AssertionError("expected failed lookup");
        } catch (IllegalStateException expected) {
            // A transient failure must not be cached.
        }
        check(visibility.check(host), "plugin package not visible");
        Context noLookup = new ContextWrapper(host) {
            @Override public android.content.pm.PackageManager getPackageManager() {
                throw new AssertionError("repeated plugin lookup");
            }
        };
        check(new ThumbnailManifest.Visibility(true).check(noLookup), "reuse prewarm verification");
        // The isolated fixture is pinned to the 5.7.8 plugin. The APK resolves
        // these names from the inlined manifest parser with DexKit.
        Class<?> glide = ThumbnailManifest.initializer(plugin, "com.bumptech.glide.b", "b").getDeclaringClass();
        Method get = glide.getDeclaredMethod("a", Context.class);
        get.setAccessible(true);
        Object instance;
        try (ThumbnailManifest scope = new ThumbnailManifest(host)) {
            instance = get.invoke(null, scope);
            check(glide.isInstance(instance), "plugin Glide failed to initialize");
            check(scope.getApplicationContext() == host, "manifest scope must end after lookup");
            check(host.getPackageName().equals(scope.getPackageName()), "host package after lookup");
        }
        for (int i = 0; i < 1000; i++) {
            check(visibility.check(noLookup), "visibility cache");
            check(get.invoke(null, host) == instance, "repeated Glide initialization");
        }
        Method requests = glide.getDeclaredMethod("c", Context.class);
        requests.setAccessible(true);
        check(requests.invoke(null, host) != null, "plugin Glide request manager");
        System.out.println("PASS plugin Glide scope, lookup retry and 1000 singleton/cache checks");
    }

    static void run(Context base, ClassLoader plugin) throws Exception {
        Context ctx = new ContextWrapper(base) {
            final ContentResolver synthetic = ContentResolver.wrap(new Pictures());
            @Override public ContentResolver getContentResolver() { return synthetic; }
        };
        String prefix = "com.miui.inputmethod.";
        Class<?> manager = plugin.loadClass(prefix + "MiuiClipboardManager");
        Class<?> model = plugin.loadClass(prefix + "ClipboardContentModel");
        Field flag = manager.getDeclaredField("sIsCurrentImeSupportSuperClipboard");
        flag.setAccessible(true);
        Method remove = manager.getDeclaredMethod("shouldRemoveCurrentElement", Context.class, model);
        remove.setAccessible(true);
        Method commit = manager.getDeclaredMethod("commitSingleFileUri",
                InputConnection.class, Uri.class, String.class);
        commit.setAccessible(true);
        JSONObject image = new JSONObject().put("uriType", "image/png").put("uriFileName", "green.png")
                .put("canReadFileUri", IMAGE.toString()).put("fileUri", IMAGE.toString());
        JSONObject text = new JSONObject().put("text", "sample");
        var ctor = model.getConstructor(String.class);
        Object valid = ctor.newInstance(new JSONArray().put(image).toString());
        Object plain = ctor.newInstance(new JSONArray().put(text).toString());
        Object mixed = ctor.newInstance(new JSONArray().put(image).put(text).toString());
        image.put("canReadFileUri", IMAGE + ".missing");
        Object expired = ctor.newInstance(new JSONArray().put(image).toString());

        // This is the static field of a separate plugin copy in the test VM.
        for (boolean enabled : new boolean[]{false, true}) {
            flag.setBoolean(null, enabled);
            check((boolean) remove.invoke(null, ctx, valid) != enabled, "image: " + enabled);
            check((boolean) remove.invoke(null, ctx, expired), "unreadable");
            check(!(boolean) remove.invoke(null, ctx, plain), "text");
            check(!(boolean) remove.invoke(null, ctx, mixed), "mixed");
        }
        System.out.println("PASS image gate, expired URI, text and mixed items");
        Class<?> adapter = plugin.loadClass(prefix + "InputMethodClipboardAdapter");
        Object panel = adapter.getConstructor(Context.class, android.inputmethodservice.InputMethodService.class,
                int.class).newInstance(ctx, null, 0);
        Method thumbnail = adapter.getDeclaredMethod("getImageItemMode", model);
        thumbnail.setAccessible(true);
        Object picture = thumbnail.invoke(panel, valid);
        check(picture != null && IMAGE.toString().equals(picture.getClass().getMethod("getCanReadFileUri")
                .invoke(picture)), "preview URI");
        // This plugin returns the last model even when it has no image.
        Object plainItem = thumbnail.invoke(panel, plain);
        check(plainItem == null || "".equals(plainItem.getClass().getMethod("getCanReadFileUri")
                .invoke(plainItem)), "text preview");
        System.out.println("PASS preview model selection");
        checkThumbnailLoader(base, plugin);
        Receiver receiver = new Receiver(ctx);
        receiver.accept = true;
        check((boolean) commit.invoke(null, receiver, IMAGE, "image/png"), "accept");
        receiver.accept = false;
        check(!(boolean) commit.invoke(null, receiver, IMAGE, "image/png"), "reject");
        check(!(boolean) commit.invoke(null, receiver, null, "image/png"), "null URI");
        check(!(boolean) commit.invoke(null, receiver, IMAGE, ""), "empty MIME");
        check(receiver.calls == 2, "unexpected submission");
        System.out.println("PASS image/png, grant, decode, reject, invalid input");
    }
}
