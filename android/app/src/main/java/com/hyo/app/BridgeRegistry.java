package com.hyo.app;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.util.Log;

import org.json.JSONObject;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Central registry for Android native plugins.
 * Packages can register custom HyoPlugin implementations at startup.
 */
public class BridgeRegistry {
    private static final String TAG = "HyoBridge";
    private static final Map<String, HyoPlugin> plugins = new ConcurrentHashMap<>();
    private static volatile Activity attachedActivity = null;

    public static void register(HyoPlugin plugin) {
        if (plugin != null && plugin.getName() != null && !plugin.getName().isEmpty()) {
            HyoPlugin previous = plugins.put(plugin.getName(), plugin);
            if (previous != null) {
                try {
                    previous.onDetach();
                } catch (Throwable t) {
                    Log.w(TAG, "Error detaching replaced plugin " + plugin.getName(), t);
                }
            }
            if (attachedActivity != null) {
                try {
                    plugin.onAttach(attachedActivity);
                } catch (Throwable t) {
                    Log.e(TAG, "Error attaching plugin " + plugin.getName(), t);
                }
            }
            Log.i(TAG, "Registered native plugin: " + plugin.getName() + "@" + plugin.getVersion());
        }
    }

    public static boolean unregister(String name) {
        if (name == null) return false;
        HyoPlugin removed = plugins.remove(name);
        if (removed != null) {
            try {
                removed.onDetach();
            } catch (Throwable t) {
                Log.w(TAG, "Error detaching plugin " + name, t);
            }
            return true;
        }
        return false;
    }

    public static boolean hasPlugin(String name) {
        return name != null && plugins.containsKey(name);
    }

    /**
     * Called from C++ JNI to discover all registered plugins dynamically.
     */
    public static String[] listPlugins() {
        return plugins.keySet().toArray(new String[0]);
    }

    /**
     * Lifecycle teardown: detach all plugins and clear Activity reference to prevent leaks.
     */
    public static void destroyAll() {
        for (Map.Entry<String, HyoPlugin> entry : plugins.entrySet()) {
            try {
                entry.getValue().onDetach();
            } catch (Throwable t) {
                Log.w(TAG, "Error detaching plugin " + entry.getKey(), t);
            }
        }
        plugins.clear();
        attachedActivity = null;
    }

    /**
     * Called from C++ JNI: returns [resultJsonOrNull, errorStringOrNull].
     */
    public static String[] dispatch(String module, String method, String argsJson) {
        HyoPlugin plugin = plugins.get(module);
        if (plugin == null) {
            return new String[]{null, "Plugin '" + module + "' is not registered"};
        }
        try {
            String res = plugin.handleCall(method, argsJson != null ? argsJson : "{}");
            return new String[]{res != null ? res : "{}", null};
        } catch (Throwable t) {
            return new String[]{null, t.getMessage() != null ? t.getMessage() : t.toString()};
        }
    }

    public static void initDefaults(final Activity activity) {
        attachedActivity = activity;

        // Built-in device info plugin
        register(new HyoPlugin() {
            @Override
            public String getName() { return "device"; }

            @Override
            public String handleCall(String method, String argsJson) throws Exception {
                if ("getInfo".equals(method)) {
                    JSONObject obj = new JSONObject();
                    obj.put("manufacturer", Build.MANUFACTURER);
                    obj.put("model", Build.MODEL);
                    obj.put("sdkInt", Build.VERSION.SDK_INT);
                    obj.put("release", Build.VERSION.RELEASE);
                    return obj.toString();
                }
                throw new IllegalArgumentException("Unknown method: " + method);
            }
        });

        // Built-in clipboard plugin (thread-safe UI-thread access)
        register(new HyoPlugin() {
            private Activity act;

            @Override
            public String getName() { return "clipboard"; }

            @Override
            public void onAttach(Activity a) { this.act = a; }

            @Override
            public void onDetach() { this.act = null; }

            @Override
            public String handleCall(String method, String argsJson) throws Exception {
                final Activity target = act;
                if (target == null) {
                    throw new IllegalStateException("Clipboard plugin is detached");
                }
                ClipboardManager cm = (ClipboardManager) target.getSystemService(Context.CLIPBOARD_SERVICE);
                if ("setText".equals(method)) {
                    JSONObject args = new JSONObject(argsJson);
                    String text = args.optString("text", "");
                    target.runOnUiThread(() -> {
                        if (cm != null) {
                            cm.setPrimaryClip(ClipData.newPlainText("hyo", text));
                        }
                    });
                    return "{\"ok\":true}";
                } else if ("getText".equals(method)) {
                    AtomicReference<String> ref = new AtomicReference<>("");
                    CountDownLatch latch = new CountDownLatch(1);
                    target.runOnUiThread(() -> {
                        try {
                            if (cm != null && cm.hasPrimaryClip() && cm.getPrimaryClip() != null && cm.getPrimaryClip().getItemCount() > 0) {
                                CharSequence cs = cm.getPrimaryClip().getItemAt(0).coerceToText(target);
                                if (cs != null) ref.set(cs.toString());
                            }
                        } finally {
                            latch.countDown();
                        }
                    });
                    latch.await(2, TimeUnit.SECONDS);
                    return new JSONObject().put("text", ref.get()).toString();
                }
                throw new IllegalArgumentException("Unknown method: " + method);
            }
        });

        // Built-in share sheet plugin
        register(new HyoPlugin() {
            private Activity act;

            @Override
            public String getName() { return "share"; }

            @Override
            public void onAttach(Activity a) { this.act = a; }

            @Override
            public void onDetach() { this.act = null; }

            @Override
            public String handleCall(String method, String argsJson) throws Exception {
                final Activity target = act;
                if (target == null) {
                    throw new IllegalStateException("Share plugin is detached");
                }
                if ("text".equals(method)) {
                    JSONObject args = new JSONObject(argsJson);
                    String text = args.optString("text", "");
                    String title = args.optString("title", "Share");
                    target.runOnUiThread(() -> {
                        Intent sendIntent = new Intent(Intent.ACTION_SEND);
                        sendIntent.putExtra(Intent.EXTRA_TEXT, text);
                        sendIntent.setType("text/plain");
                        target.startActivity(Intent.createChooser(sendIntent, title));
                    });
                    return "{\"ok\":true}";
                }
                throw new IllegalArgumentException("Unknown method: " + method);
            }
        });
    }
}
