package io.github.lselisi.skytap;

import android.view.MotionEvent;

final class TouchSample {
    final int actionMasked;
    final int actionIndex;
    final int pointerId;
    final int[] ids;
    final float[] x;
    final float[] y;
    final int screenW;
    final int screenH;
    final boolean mainWindowFocused;

    private TouchSample(int actionMasked, int actionIndex, int pointerId, int[] ids,
                        float[] x, float[] y, int screenW, int screenH, boolean focused) {
        this.actionMasked = actionMasked;
        this.actionIndex = actionIndex;
        this.pointerId = pointerId;
        this.ids = ids;
        this.x = x;
        this.y = y;
        this.screenW = screenW;
        this.screenH = screenH;
        this.mainWindowFocused = focused;
    }

    static TouchSample capture(MotionEvent ev, int screenW, int screenH, boolean focused) {
        int n = ev.getPointerCount();
        int[] ids = new int[n];
        float[] x = new float[n];
        float[] y = new float[n];
        for (int i = 0; i < n; i++) {
            ids[i] = ev.getPointerId(i);
            x[i] = ev.getRawX(i);
            y[i] = ev.getRawY(i);
        }
        int actionMasked = ev.getActionMasked();
        int actionIndex = ev.getActionIndex();
        int pid = (actionIndex >= 0 && actionIndex < n) ? ids[actionIndex] : -1;
        return new TouchSample(actionMasked, actionIndex, pid, ids, x, y, screenW, screenH, focused);
    }

    int indexOf(int pointerId) {
        for (int i = 0; i < ids.length; i++) {
            if (ids[i] == pointerId) return i;
        }
        return -1;
    }
}
