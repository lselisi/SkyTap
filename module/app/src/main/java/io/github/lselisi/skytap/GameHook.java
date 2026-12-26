package io.github.lselisi.skytap;

import android.app.Activity;
import android.view.MotionEvent;
import android.view.SurfaceView;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;

import java.lang.reflect.Method;

import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;

final class GameHook {
    private static boolean installed = false;
    private static TouchController controller;

    private GameHook() {}

    static void install() {
        if (installed) return;
        installed = true;
        controller = new TouchController();
        try {
            hook("dispatchTouchEvent", MotionEvent.class);
            hook("onWindowFocusChanged", boolean.class);
            hook("onPause");
            hook("onDestroy");
            Diag.i("hooks installed in " + Protocol.TARGET_PACKAGE);
            Diag.xlog("hooks installed");
        } catch (Throwable t) {
            Diag.e("hook install failed", t);
            Diag.xlog("hook install failed: " + t);
        }
    }

    private static void hook(String name, Class<?>... params) throws NoSuchMethodException {
        Method m = Activity.class.getDeclaredMethod(name, params);
        XposedBridge.hookMethod(m, new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam param) {
                try {
                    Activity activity = (Activity) param.thisObject;
                    if (!Protocol.MAIN_ACTIVITY.equals(activity.getClass().getName())) return;
                    if ("dispatchTouchEvent".equals(name)) {
                        onDispatch(activity, (MotionEvent) param.args[0]);
                    } else if ("onWindowFocusChanged".equals(name)) {
                        controller.onWindowFocus(Boolean.TRUE.equals(param.args[0]));
                    } else {
                        controller.onWindowFocus(false);
                    }
                } catch (Throwable t) {
                    Diag.e("hook callback error", t);
                    Diag.xlog("hook callback error: " + t);
                }
            }
        });
    }

    private static void onDispatch(Activity activity, MotionEvent ev) {
        if (ev == null) return;
        int action = ev.getActionMasked();
        boolean down = action == MotionEvent.ACTION_DOWN || action == MotionEvent.ACTION_POINTER_DOWN;
        boolean up = action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_POINTER_UP;
        if (!down && !up && action != MotionEvent.ACTION_CANCEL) return;
        Window window = activity.getWindow();
        if (window == null) return;
        View decor = window.getDecorView();
        boolean focused = decor != null
                && decor.hasWindowFocus()
                && decor.getWindowVisibility() == View.VISIBLE
                && !activity.isFinishing()
                && !activity.isDestroyed();
        int screenW = activity.getResources().getDisplayMetrics().widthPixels;
        int screenH = activity.getResources().getDisplayMetrics().heightPixels;
        TouchSample sample = TouchSample.capture(ev, screenW, screenH, focused);
        SurfaceView sv = null;
        if (focused && down && Protocol.inZone(sample.nx, sample.ny)) {
            sv = findLargestSurface(decor);
        }
        controller.onTouchSample(sample, sv);
    }

    private static SurfaceView findLargestSurface(View root) {
        if (root == null) return null;
        SurfaceView found = null;
        try {
            if (root instanceof SurfaceView) {
                found = (SurfaceView) root;
            } else if (root instanceof ViewGroup) {
                ViewGroup g = (ViewGroup) root;
                long best = -1;
                for (int i = 0; i < g.getChildCount(); i++) {
                    SurfaceView c = findLargestSurface(g.getChildAt(i));
                    if (c != null) {
                        long area = (long) c.getWidth() * c.getHeight();
                        if (area > best) {
                            best = area;
                            found = c;
                        }
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        return found;
    }
}
