package io.github.lselisi.skytap;

import java.util.Arrays;

public final class CoreSelfTest {
    private static int checks = 0;

    private CoreSelfTest() {}

    public static void main(String[] args) {
        testZones();
        testProtocolConstants();
        testCooldown();
        testWhiteAnchorDetector();
        System.out.println("ALL TESTS PASSED (" + checks + " checks)");
    }

    private static void check(boolean cond, String name) {
        checks++;
        if (!cond) throw new AssertionError("FAILED: " + name);
    }

    private static void testZones() {
        final float[] h = Protocol.ZONE_H;
        check(h[0] == 0.010f && h[1] == 0.250f && h[2] == 0.080f && h[3] == 0.750f, "H constants");
        check(Protocol.inZone(0.010f, 0.250f), "H top-left inclusive");
        check(Protocol.inZone(0.080f, 0.750f), "H bottom-right inclusive");
        check(!Protocol.inZone(0.0099f, 0.30f), "H left outside");
        check(!Protocol.inZone(0.0801f, 0.30f), "H right outside");
        check(!Protocol.inZone(0.05f, 0.2499f), "H top outside");
        check(!Protocol.inZone(0.05f, 0.7501f), "H bottom outside");
        check(!Protocol.inZone(0.03f, 0.96f), "old lower-left zone is outside H");
        check(Protocol.SHIFT_COOLDOWN_MS == 10000L, "H cooldown is 10 seconds");
        check(Protocol.SHIFT_MAX_HOLD_MS == 10000L, "H max hold is 10 seconds");
    }

    private static void testProtocolConstants() {
        check(Protocol.PORT == 45731, "daemon port");
        check(Protocol.AUTH_TOKEN != null && !Protocol.AUTH_TOKEN.isEmpty(), "auth token");
        check("AUTH".equals(Protocol.CMD_AUTH), "auth command");
        check("PING".equals(Protocol.CMD_PING), "ping command");
        check("SD".equals(Protocol.CMD_SHIFT_DOWN), "shift down command");
        check("SU".equals(Protocol.CMD_SHIFT_UP), "shift up command");
        check("OK".equals(Protocol.RESP_OK), "OK response");
        check("PONG".equals(Protocol.RESP_PONG), "PONG response");
        check("ERR".equals(Protocol.RESP_ERR), "ERR response");
        check(!Protocol.CMD_AUTH.equals(Protocol.CMD_PING)
                && !Protocol.CMD_AUTH.equals(Protocol.CMD_SHIFT_DOWN)
                && !Protocol.CMD_AUTH.equals(Protocol.CMD_SHIFT_UP)
                && !Protocol.CMD_PING.equals(Protocol.CMD_SHIFT_DOWN)
                && !Protocol.CMD_PING.equals(Protocol.CMD_SHIFT_UP)
                && !Protocol.CMD_SHIFT_DOWN.equals(Protocol.CMD_SHIFT_UP), "commands are distinct");
    }

    private static void testCooldown() {
        Cooldown c = new Cooldown();
        check(!c.isActive(0L), "cooldown initially inactive");
        check(!c.isActive(Long.MAX_VALUE), "cooldown never armed");
        c.start(1000L, Protocol.SHIFT_COOLDOWN_MS);
        check(c.isActive(1000L), "cooldown active at trigger time");
        check(c.isActive(10999L), "cooldown active before 10s");
        check(!c.isActive(11000L), "cooldown ends at 10s boundary");
        check(!c.isActive(12000L), "cooldown remains inactive");
        c.start(20000L, Protocol.SHIFT_COOLDOWN_MS);
        check(c.isActive(29999L), "new trigger restarts cooldown");
        check(!c.isActive(30000L), "restarted cooldown ends at boundary");
        Cooldown custom = new Cooldown();
        custom.start(500L, 100L);
        check(custom.isActive(599L) && !custom.isActive(600L), "cooldown duration is parameterized");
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
