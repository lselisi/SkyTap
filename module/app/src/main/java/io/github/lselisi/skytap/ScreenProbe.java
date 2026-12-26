package io.github.lselisi.skytap;

import android.graphics.Bitmap;
import android.graphics.Rect;
import android.os.Handler;
import android.view.PixelCopy;
import android.view.Surface;
import android.view.SurfaceHolder;
import android.view.SurfaceView;

import java.lang.ref.WeakReference;

final class ScreenProbe {
    interface Callback {
        void onResult(boolean pass);
    }

    private final Handler handler;
    private WeakReference<SurfaceView> nextView;
    private Callback nextCallback;
    private boolean busy;
    private Bitmap buffer;
    private int[] pixels;
    private int bufW;
    private int bufH;

    ScreenProbe(Handler handler) {
        this.handler = handler;
    }

    void verify(WeakReference<SurfaceView> viewRef, Callback cb) {
        if (busy) {
            nextView = viewRef;
            nextCallback = cb;
            return;
        }
        start(viewRef, cb);
    }

    private void start(WeakReference<SurfaceView> viewRef, Callback cb) {
        busy = true;
        SurfaceView view = viewRef == null ? null : viewRef.get();
        if (view == null) {
            Diag.w("B fail: SurfaceView reference is null");
            finish(cb, false);
            return;
        }
        SurfaceHolder holder = view.getHolder();
        Surface surface = holder == null ? null : holder.getSurface();
        int w = view.getWidth();
        int h = view.getHeight();
        if (surface == null || !surface.isValid() || w <= 0 || h <= 0) {
            Diag.w("B fail: surface not ready holder=" + (holder != null)
                    + " valid=" + (surface != null && surface.isValid()) + " " + w + "x" + h);
            finish(cb, false);
            return;
        }
        final int left = (int) Math.floor(w * WhiteAnchorDetector.ROI_LEFT);
        final int top = (int) Math.floor(h * WhiteAnchorDetector.ROI_TOP);
        final int right = Math.min(w, (int) Math.ceil(w * WhiteAnchorDetector.ROI_RIGHT));
        final int bottom = Math.min(h, (int) Math.ceil(h * WhiteAnchorDetector.ROI_BOTTOM));
        final int rw = right - left;
        final int rh = bottom - top;
        if (rw <= 0 || rh <= 0) {
            Diag.w("B fail: empty ROI " + left + "," + top + "," + right + "," + bottom);
            finish(cb, false);
            return;
        }
        final int srcW = w;
        final int srcH = h;
        try {
            if (buffer == null || bufW != rw || bufH != rh) {
                if (buffer != null) buffer.recycle();
                buffer = Bitmap.createBitmap(rw, rh, Bitmap.Config.ARGB_8888);
                pixels = new int[rw * rh];
                bufW = rw;
                bufH = rh;
            }
            Diag.i("B probe: view=" + view.getClass().getName() + " " + w + "x" + h
                    + " roi=[" + left + "," + top + "," + right + "," + bottom + "]");
            final Bitmap bmp = buffer;
            final int[] px = pixels;
            PixelCopy.request(surface, new Rect(left, top, right, bottom), bmp,
                    new PixelCopy.OnPixelCopyFinishedListener() {
                        @Override
                        public void onPixelCopyFinished(int copyResult) {
                            boolean ok = false;
                            try {
                                if (copyResult == PixelCopy.SUCCESS) {
                                    bmp.getPixels(px, 0, rw, 0, 0, rw, rh);
                                    ok = WhiteAnchorDetector.matches(
                                            px, rw, rh, srcW, srcH, left, top);
                                    if (!ok) Diag.i("B fail: white anchor not matched in ROI");
                                } else {
                                    Diag.w("B fail: PixelCopy result=" + copyResult);
                                }
                            } catch (Throwable t) {
                                Diag.e("B fail: pixel read threw", t);
                            } finally {
                                finish(cb, ok);
                            }
                        }
                    }, handler);
        } catch (Throwable t) {
            Diag.e("B fail: PixelCopy.request threw", t);
            finish(cb, false);
        }
    }

    private void finish(Callback cb, boolean ok) {
        try {
            cb.onResult(ok);
        } catch (Throwable t) {
            Diag.e("B callback threw", t);
        } finally {
            busy = false;
            if (nextCallback != null) {
                WeakReference<SurfaceView> viewRef = nextView;
                Callback cbNext = nextCallback;
                nextView = null;
                nextCallback = null;
                start(viewRef, cbNext);
            }
        }
    }
}
