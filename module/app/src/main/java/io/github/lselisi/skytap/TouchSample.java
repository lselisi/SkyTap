package io.github.lselisi.skytap;

import android.view.MotionEvent;

final class TouchSample {
    final int actionMasked;
    final int pointerId;
    final float nx;
    final float ny;
    final boolean mainWindowFocused;

    private TouchSample(int actionMasked, int pointerId, float nx, float ny, boolean mainWindowFocused) {
        this.actionMasked = actionMasked;
        this.pointerId = pointerId;
        this.nx = nx;
        this.ny = ny;
        this.mainWindowFocused = mainWindowFocused;
    }

    static TouchSample capture(MotionEvent ev, int screenW, int screenH, boolean mainWindowFocused) {
        int action = ev.getActionMasked();
        int index = ev.getActionIndex();
        int pointerId = index >= 0 && index < ev.getPointerCount() ? ev.getPointerId(index) : -1;
        float nx = -1f;
        float ny = -1f;
        if ((action == MotionEvent.ACTION_DOWN || action == MotionEvent.ACTION_POINTER_DOWN)
                && pointerId >= 0 && screenW > 0 && screenH > 0) {
            nx = ev.getRawX(index) / screenW;
            ny = ev.getRawY(index) / screenH;
        }
        return new TouchSample(action, pointerId, nx, ny, mainWindowFocused);
    }
}
