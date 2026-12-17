package io.github.lselisi.skytap;

import android.util.Log;

import de.robv.android.xposed.XposedBridge;

final class Diag {
    private static final String TAG = "SkyTap";

    private Diag() {}

    static void i(String msg) {
        if (BuildInfo.DEBUG_LOGS) Log.i(TAG, msg);
    }

    static void w(String msg) {
        if (BuildInfo.DEBUG_LOGS) Log.w(TAG, msg);
    }

    static void e(String msg, Throwable t) {
        if (BuildInfo.DEBUG_LOGS) Log.e(TAG, msg, t);
    }

    static void xlog(String msg) {
        if (BuildInfo.DEBUG_LOGS) XposedBridge.log("SkyTap: " + msg);
    }
}
