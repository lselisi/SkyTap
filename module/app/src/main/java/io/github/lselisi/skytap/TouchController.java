package io.github.lselisi.skytap;

import android.os.Handler;
import android.os.HandlerThread;
import android.view.MotionEvent;
import android.view.SurfaceView;

import java.lang.ref.WeakReference;

final class TouchController {
    private final Handler handler;
    private final BridgeClient bridge = new BridgeClient();
    private final ScreenProbe probe;

    private boolean activityFocused = false;
    private WeakReference<SurfaceView> lastSurface = new WeakReference<SurfaceView>(null);

    private int shiftPointer = -1;
    private boolean shiftPending = false;
    private boolean shiftActive = false;
    private long shiftGen = 0L;

    private final CHoldGate cGate = new CHoldGate();

    private volatile boolean cTracking = false;

    private final Runnable shiftWatchdog = new Runnable() {
        @Override
        public void run() {
            if (!shiftActive) return;
            shiftActive = false;
            shiftPointer = -1;
            ++shiftGen;
            boolean ok = bridge.shiftUp();
            Diag.w("SHIFT watchdog released after max hold; send=" + ok);
        }
    };

    private final Runnable cLongPress = new Runnable() {
        @Override
        public void run() {
            if (!cGate.isWaiting() || cGate.pointer() < 0) return;
            if (!activityFocused) {
                clearC(false);
                return;
            }
            final long gen = cGate.generation();
            final int pid = cGate.pointer();
            if (!cGate.startProbe(pid, gen)) return;
            Diag.i("C long-press reached; B checking...");
            probe.verify(lastSurface, new ScreenProbe.Callback() {
                @Override
                public void onResult(boolean pass) {
                    int result = cGate.onProbeResult(pid, gen, pass);
                    if (result == CHoldGate.RESULT_STALE) return;
                    cTracking = cGate.isTracking();
                    if (result == CHoldGate.RESULT_TRIGGER) {
                        if (bridge.shortPressC()) {
                            Diag.i("B pass -> C short press " + Protocol.C_SHORT_MS + "ms");
                        } else {
                            Diag.i("B pass but daemon unavailable -> C not triggered");
                        }
                    } else {
                        Diag.i("B deny -> C not triggered");
                    }
                }
            });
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

    boolean isTrackingC() {
        return cTracking;
    }

    void onWindowFocus(final boolean hasFocus) {
        handler.post(new Runnable() {
            @Override
            public void run() {
                if (hasFocus) {
                    activityFocused = true;
                    Diag.i("A+ main window focused");
                } else {
                    activityFocused = false;
                    cancelGestures("window focus lost");
                }
            }
        });
    }

    private void handleSample(TouchSample s, SurfaceView surfaceView) {
        if (!s.mainWindowFocused) {
            if (activityFocused || shiftActive || shiftPending || cGate.pointer() >= 0) {
                activityFocused = false;
                cancelGestures("A- main window not focused");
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
            case MotionEvent.ACTION_POINTER_DOWN: {
                int idx = s.actionIndex;
                if (idx < 0 || idx >= s.ids.length || s.screenW <= 0 || s.screenH <= 0) break;
                int pid = s.ids[idx];
                float nx = s.x[idx] / s.screenW;
                float ny = s.y[idx] / s.screenH;
                if (shiftPointer == -1 && Protocol.inZone(Protocol.ZONE_SHIFT, nx, ny)) {
                    startShift(pid);
                }
                if (cGate.pointer() == -1 && Protocol.inZone(Protocol.ZONE_C, nx, ny)) {
                    startC(pid);
                }
                break;
            }
            case MotionEvent.ACTION_MOVE: {
                if (cGate.isTracking()) {
                    int idx = s.indexOf(cGate.pointer());
                    if (idx < 0) {
                        clearC(true);
                        break;
                    }
                    float nx = s.x[idx] / s.screenW;
                    float ny = s.y[idx] / s.screenH;

                    if (nx < Protocol.ZONE_C[0] - 0.006f || nx > Protocol.ZONE_C[2] + 0.006f
                            || ny < Protocol.ZONE_C[1] - 0.006f || ny > Protocol.ZONE_C[3] + 0.006f) {
                        clearC(true);
                    }
                }
                break;
            }
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_POINTER_UP: {
                int pid = s.pointerId;
                if (pid == shiftPointer) {
                    boolean wasActive = shiftActive;
                    releaseShift(true, "pointer up");
                    if (!wasActive) {
                        Diag.i("H gesture ended before B result");
                    }
                }
                if (pid == cGate.pointer()) clearC(false);
                break;
            }
            case MotionEvent.ACTION_CANCEL: {
                cancelGestures("touch cancel");
                break;
            }
            default:
                break;
        }
    }

    private void startShift(final int pid) {
        shiftPointer = pid;
        shiftPending = true;
        shiftActive = false;
        final long gen = ++shiftGen;
        Diag.i("H zone down; A+ pass, B checking...");
        probe.verify(lastSurface, new ScreenProbe.Callback() {
            @Override
            public void onResult(boolean pass) {
                if (gen != shiftGen || !shiftPending || shiftPointer != pid) return;
                shiftPending = false;
                if (pass) {
                    if (bridge.shiftDown()) {
                        shiftActive = true;
                        Diag.i("B pass -> SHIFT DOWN");
                        handler.removeCallbacks(shiftWatchdog);
                        handler.postDelayed(shiftWatchdog, Protocol.SHIFT_MAX_HOLD_MS);
                    } else {
                        Diag.w("B pass but daemon unavailable -> SHIFT not triggered");
                        shiftPointer = -1;
                    }
                } else {
                    Diag.i("B deny -> SHIFT not triggered");
                    shiftPointer = -1;
                }
            }
        });
    }

    private void releaseShift(boolean sendUp, String reason) {
        boolean wasActive = shiftActive;
        shiftActive = false;
        shiftPending = false;
        shiftPointer = -1;
        ++shiftGen;
        handler.removeCallbacks(shiftWatchdog);
        if (wasActive && sendUp) {
            boolean ok = bridge.shiftUp();
            Diag.i("SHIFT UP (" + reason + "); send=" + ok);
        }
    }

    private void startC(int pid) {
        if (!cGate.begin(pid)) return;
        cTracking = true;
        handler.removeCallbacks(cLongPress);
        handler.postDelayed(cLongPress, Protocol.C_LONGPRESS_MS);
        Diag.i("C zone down; arming " + Protocol.C_LONGPRESS_MS + "ms long-press");
    }

    private void clearC(boolean logCancel) {
        handler.removeCallbacks(cLongPress);
        boolean wasWaiting = cGate.isWaiting();
        int pid = cGate.pointer();
        if (pid >= 0) {
            cGate.release(pid);
        } else {
            cGate.cancel();
        }
        cTracking = false;
        if (logCancel && wasWaiting) {
            Diag.i("C long-press cancelled");
        }
    }

    private void cancelGestures(String reason) {
        boolean any = shiftActive || shiftPending || shiftPointer >= 0 || cGate.pointer() >= 0;
        releaseShift(true, reason);
        clearC(true);
        if (any) Diag.i("gestures cancelled: " + reason);
    }
}
