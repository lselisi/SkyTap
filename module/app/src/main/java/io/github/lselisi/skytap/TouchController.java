package io.github.lselisi.skytap;

import android.os.Handler;
import android.os.HandlerThread;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.SurfaceView;

import java.lang.ref.WeakReference;

final class TouchController {
    private final Handler handler;
    private final BridgeClient bridge = new BridgeClient();
    private final ScreenProbe probe;
    private final Cooldown cooldown = new Cooldown();

    private boolean activityFocused;
    private WeakReference<SurfaceView> lastSurface = new WeakReference<SurfaceView>(null);

    private int shiftPointer = -1;
    private boolean shiftPending;
    private boolean shiftActive;
    private long shiftGen;

    private final Runnable shiftWatchdog = new Runnable() {
        @Override
        public void run() {
            if (!shiftActive) return;
            shiftActive = false;
            shiftPointer = -1;
            ++shiftGen;
            boolean ok = bridge.shiftUp();
            Diag.w("SHIFT watchdog released; send=" + ok);
        }
    };

    TouchController() {
        HandlerThread thread = new HandlerThread("SkyTap");
        thread.start();
        handler = new Handler(thread.getLooper());
        probe = new ScreenProbe(handler);
    }

    void onTouchSample(final TouchSample sample, final SurfaceView surfaceView) {
        handler.post(new Runnable() {
            @Override
            public void run() {
                handleSample(sample, surfaceView);
            }
        });
    }

    void onWindowFocus(final boolean hasFocus) {
        handler.post(new Runnable() {
            @Override
            public void run() {
                if (hasFocus) {
                    if (!activityFocused) {
                        activityFocused = true;
                        Diag.i("A+ main window focused");
                    }
                } else {
                    activityFocused = false;
                    cancelShift("window focus lost");
                }
            }
        });
    }

    private void handleSample(TouchSample s, SurfaceView surfaceView) {
        if (!s.mainWindowFocused) {
            if (activityFocused || shiftActive || shiftPending) {
                activityFocused = false;
                cancelShift("A- main window not focused");
            }
            return;
        }
        if (!activityFocused) {
            activityFocused = true;
            Diag.i("A+ main window focused (touch)");
        }
        if (surfaceView != null) lastSurface = new WeakReference<SurfaceView>(surfaceView);

        switch (s.actionMasked) {
            case MotionEvent.ACTION_DOWN:
            case MotionEvent.ACTION_POINTER_DOWN:
                if (shiftPointer == -1 && s.pointerId >= 0 && Protocol.inZone(s.nx, s.ny)) {
                    if (cooldown.isActive(SystemClock.elapsedRealtime())) {
                        Diag.i("H zone down ignored: cooldown");
                    } else {
                        startShift(s.pointerId);
                    }
                }
                break;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_POINTER_UP:
                if (s.pointerId == shiftPointer) {
                    boolean wasActive = shiftActive;
                    releaseShift("pointer up");
                    if (!wasActive) Diag.i("H gesture ended before B result");
                }
                break;
            case MotionEvent.ACTION_CANCEL:
                cancelShift("touch cancel");
                break;
            default:
                break;
        }
    }

    private void startShift(final int pointerId) {
        shiftPointer = pointerId;
        shiftPending = true;
        shiftActive = false;
        final long gen = ++shiftGen;
        Diag.i("H zone down; A+ pass, B checking...");
        probe.verify(lastSurface, new ScreenProbe.Callback() {
            @Override
            public void onResult(boolean pass) {
                if (gen != shiftGen || !shiftPending || shiftPointer != pointerId) return;
                shiftPending = false;
                if (!pass) {
                    Diag.i("B deny -> SHIFT not triggered");
                    shiftPointer = -1;
                    return;
                }
                if (!bridge.shiftDown()) {
                    Diag.w("B pass but daemon unavailable -> SHIFT not triggered");
                    shiftPointer = -1;
                    return;
                }
                shiftActive = true;
                cooldown.start(SystemClock.elapsedRealtime(), Protocol.SHIFT_COOLDOWN_MS);
                Diag.i("B pass -> SHIFT DOWN; cooldown " + Protocol.SHIFT_COOLDOWN_MS + "ms");
                handler.removeCallbacks(shiftWatchdog);
                handler.postDelayed(shiftWatchdog, Protocol.SHIFT_MAX_HOLD_MS);
            }
        });
    }

    private void releaseShift(String reason) {
        boolean wasActive = shiftActive;
        shiftActive = false;
        shiftPending = false;
        shiftPointer = -1;
        ++shiftGen;
        handler.removeCallbacks(shiftWatchdog);
        if (wasActive) {
            boolean ok = bridge.shiftUp();
            Diag.i("SHIFT UP (" + reason + "); send=" + ok);
        }
    }

    private void cancelShift(String reason) {
        boolean any = shiftActive || shiftPending || shiftPointer >= 0;
        releaseShift(reason);
        if (any) Diag.i("gesture cancelled: " + reason);
    }
}
