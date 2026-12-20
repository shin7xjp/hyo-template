package com.hyo.app;

import android.app.Activity;

/**
 * Interface for native Android plugins exposed to Lua via `hyo.bridge.call(module, method, argsJson, cb)`.
 */
public interface HyoPlugin {
    String getName();

    default String getVersion() {
        return "0.1.0";
    }

    default String[] getRequiredPermissions() {
        return new String[0];
    }

    default void onAttach(Activity activity) {}

    default void onDetach() {}

    String handleCall(String method, String argsJson) throws Exception;
}
