package io.github.lselisi.skytap;

import java.util.Arrays;

public final class CoreSelfTest {
    private static int checks = 0;

    private CoreSelfTest() {}

    public static void main(String[] args) {
        testZones();
        testProtocolConstants();
        testCHoldGate();
        testWhiteAnchorDetector();
        System.out.println("ALL TESTS PASSED (" + checks + " checks)");
    }

    private static void check(boolean cond, String name) {
        checks++;
        if (!cond) throw new AssertionError("FAILED: " + name);
    }

    private static void testZones() {
        final float[] h = Protocol.ZONE_SHIFT;
        check(h[0] == 0.010f && h[1] == 0.250f && h[2] == 0.080f && h[3] == 0.750f, "H constants");
        check(Protocol.inZone(h, 0.010f, 0.250f), "H top-left inclusive");
        check(Protocol.inZone(h, 0.080f, 0.750f), "H bottom-right inclusive");
        check(!Protocol.inZone(h, 0.0099f, 0.30f), "H left outside");
        check(!Protocol.inZone(h, 0.0801f, 0.30f), "H right outside");
        check(!Protocol.inZone(h, 0.05f, 0.2499f), "H top outside");
        check(!Protocol.inZone(h, 0.05f, 0.7501f), "H bottom outside");

        final float[] c = Protocol.ZONE_C;
        check(Protocol.inZone(c, 0.005f, 0.920f), "C top-left inclusive");
        check(Protocol.inZone(c, 0.080f, 0.995f), "C bottom-right inclusive");
        check(!Protocol.inZone(c, 0.0049f, 0.95f), "C left outside");
        check(!Protocol.inZone(c, 0.0801f, 0.95f), "C right outside");
        check(!Protocol.inZone(c, 0.03f, 0.9199f), "C top outside");
        check(!Protocol.inZone(c, 0.03f, 0.9951f), "C bottom outside");
        check(Protocol.C_LONGPRESS_MS == 1000L, "C hold is 1 second");
        check(Protocol.C_SHORT_MS == 50L, "C short press is 50 ms");
    }

    private static void testProtocolConstants() {
        check(Protocol.PORT == 45731, "daemon port");
        check(Protocol.AUTH_TOKEN != null && !Protocol.AUTH_TOKEN.isEmpty(), "auth token");
        check("AUTH".equals(Protocol.CMD_AUTH), "auth command");
        check("PING".equals(Protocol.CMD_PING), "ping command");
        check("SD".equals(Protocol.CMD_SHIFT_DOWN), "shift down command");
        check("SU".equals(Protocol.CMD_SHIFT_UP), "shift up command");
        check("C".equals(Protocol.CMD_C), "C command");
        check("OK".equals(Protocol.RESP_OK), "OK response");
        check("PONG".equals(Protocol.RESP_PONG), "PONG response");
        check("ERR".equals(Protocol.RESP_ERR), "ERR response");
        check(!Protocol.CMD_AUTH.equals(Protocol.CMD_PING)
                && !Protocol.CMD_SHIFT_DOWN.equals(Protocol.CMD_SHIFT_UP)
                && !Protocol.CMD_C.equals(Protocol.CMD_PING), "commands are distinct");
    }

    private static void testCHoldGate() {
        CHoldGate g = new CHoldGate();
        check(g.state() == CHoldGate.NONE && g.pointer() == -1, "gate initial NONE");
        check(g.begin(7), "begin pointer 7");
        check(g.state() == CHoldGate.WAIT && g.isWaiting() && g.isTracking(), "gate WAIT");
        check(!g.begin(8), "second pointer ignored while active");
        long gen = g.generation();
        check(g.onProbeResult(7, gen, true) == CHoldGate.RESULT_STALE, "no result before timer");
        check(g.startProbe(7, gen), "timer starts probe");
        check(g.state() == CHoldGate.PROBE && g.isTracking(), "gate PROBE");
        check(!g.startProbe(7, gen), "timer cannot re-arm probe");
        long gen2 = g.generation();
        check(g.onProbeResult(7, gen2, true) == CHoldGate.RESULT_TRIGGER, "probe pass triggers immediately (finger still down)");
        check(g.state() == CHoldGate.DONE && !g.isTracking(), "gate DONE, no longer tracking");
        check(g.onProbeResult(7, gen2, true) == CHoldGate.RESULT_STALE, "duplicate callback is stale");
        check(!g.startProbe(7, gen2), "cannot retrigger while finger down");
        check(g.release(8) == false, "release wrong pointer ignored");
        check(g.release(7), "release resets");
        check(g.state() == CHoldGate.NONE && g.pointer() == -1, "gate NONE after release");
        check(g.begin(9), "new gesture after release");
        check(g.generation() != gen2, "generation advances");

        CHoldGate n = new CHoldGate();
        n.begin(1);
        long ng = n.generation();
        n.release(1);
        check(!n.startProbe(1, ng), "stale timer after early up rejected");
        n.begin(2);
        long ng2 = n.generation();
        n.cancel();
        check(!n.startProbe(2, ng2), "stale timer after cancel rejected");

        CHoldGate d = new CHoldGate();
        d.begin(3);
        long dg = d.generation();
        d.startProbe(3, dg);
        check(d.onProbeResult(3, dg, false) == CHoldGate.RESULT_DENY, "probe deny");
        check(d.state() == CHoldGate.FAILED && !d.isTracking(), "gate FAILED");
        check(!d.startProbe(3, dg), "failed can't trigger");
        check(d.release(3), "release after failed");

        CHoldGate p = new CHoldGate();
        p.begin(4);
        long pg = p.generation();
        p.startProbe(4, pg);
        p.release(4);
        check(p.onProbeResult(4, pg, true) == CHoldGate.RESULT_STALE, "late pass after up ignored");
        check(p.state() == CHoldGate.NONE, "late pass does not change state");
    }

    private static int rgb(int r, int g, int b) {
        return 0xff000000 | (r << 16) | (g << 8) | b;
    }

    private static int[] roiDims(int srcW, int srcH) {
        int left = (int) Math.floor(srcW * WhiteAnchorDetector.ROI_LEFT);
        int top = (int) Math.floor(srcH * WhiteAnchorDetector.ROI_TOP);
        int right = Math.min(srcW, (int) Math.ceil(srcW * WhiteAnchorDetector.ROI_RIGHT));
        int bottom = Math.min(srcH, (int) Math.ceil(srcH * WhiteAnchorDetector.ROI_BOTTOM));
        return new int[] { left, top, right - left, bottom - top };
    }

    private static int[] syntheticDrop(int srcW, int srcH, boolean drawDrop) {
        int left = (int) Math.floor(srcW * WhiteAnchorDetector.ROI_LEFT);
        int top = (int) Math.floor(srcH * WhiteAnchorDetector.ROI_TOP);
        int right = Math.min(srcW, (int) Math.ceil(srcW * WhiteAnchorDetector.ROI_RIGHT));
        int bottom = Math.min(srcH, (int) Math.ceil(srcH * WhiteAnchorDetector.ROI_BOTTOM));
        int rw = right - left;
        int rh = bottom - top;
        int[] px = new int[rw * rh];
        Arrays.fill(px, rgb(40, 90, 150));
        if (!drawDrop) return px;
        final int bw = 28;
        final int bh = 40;
        final int shapeTop = 5;
        final int centerX = 34;
        final double p = 1.5;
        final double q = 3.0;
        double peak = 0.0;
        for (int i = 1; i < 1000; i++) {
            double t = i / 1000.0;
            double v = Math.pow(t, p) * Math.sqrt(1.0 - Math.pow(t, q));
            if (v > peak) peak = v;
        }
        final int white = rgb(250, 250, 250);
        for (int y = 0; y < bh; y++) {
            double t = (y + 0.5) / bh;
            double half = (bw / 2.0) * Math.pow(t, p) * Math.sqrt(1.0 - Math.pow(t, q)) / peak;
            int w = (int) Math.round(2.0 * Math.round(half));
            if (w < 1) w = 1;
            if (w > bw) w = bw;
            int x0 = centerX - w / 2;
            int yy = shapeTop + y;
            for (int x = x0; x < x0 + w; x++) {
                if (yy >= 0 && yy < rh && x >= 0 && x < rw) px[yy * rw + x] = white;
            }
        }
        return px;
    }

    private static void testWhiteAnchorDetector() {
        final int srcW = 3168;
        final int srcH = 1440;
        int[] d = roiDims(srcW, srcH);
        int left = d[0], top = d[1], rw = d[2], rh = d[3];
        int[] drop = syntheticDrop(srcW, srcH, true);
        check(WhiteAnchorDetector.matches(drop, rw, rh, srcW, srcH, left, top), "synthetic teardrop passes");

        int[] dark = syntheticDrop(srcW, srcH, false);
        check(!WhiteAnchorDetector.matches(dark, rw, rh, srcW, srcH, left, top), "dark ROI rejected");

        int[] white = new int[rw * rh];
        Arrays.fill(white, rgb(255, 255, 255));
        check(!WhiteAnchorDetector.matches(white, rw, rh, srcW, srcH, left, top), "solid white ROI rejected");

        int[] rect = syntheticDrop(srcW, srcH, false);
        for (int y = 5; y < 45; y++) {
            for (int x = 20; x < 48; x++) rect[y * rw + x] = rgb(250, 250, 250);
        }
        check(!WhiteAnchorDetector.matches(rect, rw, rh, srcW, srcH, left, top), "bright rectangle rejected");

        int[] big = new int[rw * rh];
        Arrays.fill(big, rgb(40, 90, 150));
        for (int y = 2; y < 60; y++) {
            for (int x = 10; x < 60; x++) big[y * rw + x] = rgb(250, 250, 250);
        }
        check(!WhiteAnchorDetector.matches(big, rw, rh, srcW, srcH, left, top), "oversized blob rejected");

        check(!WhiteAnchorDetector.matches(null, rw, rh, srcW, srcH, left, top), "null pixels rejected");
        check(!WhiteAnchorDetector.matches(drop, 0, rh, srcW, srcH, left, top), "empty ROI rejected");
    }
}
