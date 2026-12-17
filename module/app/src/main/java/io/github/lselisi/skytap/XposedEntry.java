package io.github.lselisi.skytap;

import de.robv.android.xposed.IXposedHookLoadPackage;
import de.robv.android.xposed.callbacks.XC_LoadPackage;

public final class XposedEntry implements IXposedHookLoadPackage {
    @Override
    public void handleLoadPackage(XC_LoadPackage.LoadPackageParam lpparam) {
        if (!Protocol.TARGET_PACKAGE.equals(lpparam.packageName)) return;
        Diag.xlog("loading hooks for " + lpparam.packageName);
        GameHook.install();
    }
}
