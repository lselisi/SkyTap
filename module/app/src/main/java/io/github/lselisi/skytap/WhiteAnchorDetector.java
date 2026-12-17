package io.github.lselisi.skytap;

final class WhiteAnchorDetector {
    private WhiteAnchorDetector() {}

    static final float ROI_LEFT = 0.489f;
    static final float ROI_TOP = 0.050f;
    static final float ROI_RIGHT = 0.511f;
    static final float ROI_BOTTOM = 0.093f;

    private static final int WHITE_MIN = 225;
    private static final int CHROMA_MAX = 32;

    private static final float EXP_CX = 0.49983f;
    private static final float EXP_CY = 0.07135f;

    static boolean matches(int[] pixels, int roiW, int roiH, int srcW, int srcH, int roiLeft, int roiTop) {
        if (pixels == null || roiW <= 0 || roiH <= 0 || srcW <= 0 || srcH <= 0) return false;
        final int n = roiW * roiH;
        final boolean[] mask = new boolean[n];
        for (int i = 0; i < n; i++) {
            int p = pixels[i];
            int r = (p >> 16) & 0xff;
            int g = (p >> 8) & 0xff;
            int b = p & 0xff;
            int mn = Math.min(r, Math.min(g, b));
            int mx = Math.max(r, Math.max(g, b));
            mask[i] = mn >= WHITE_MIN && (mx - mn) <= CHROMA_MAX;
        }

        final boolean[] seen = new boolean[n];
        final int[] stack = new int[n];
        final int[] rowCounts = new int[roiH];
        final double screenArea = (double) srcW * srcH;

        for (int start = 0; start < n; start++) {
            if (!mask[start] || seen[start]) continue;
            java.util.Arrays.fill(rowCounts, 0);
            int sp = 0;
            stack[sp++] = start;
            seen[start] = true;
            int area = 0;
            int minX = roiW, maxX = -1, minY = roiH, maxY = -1;
            long sumX = 0, sumY = 0;
            while (sp > 0) {
                int idx = stack[--sp];
                int y = idx / roiW;
                int x = idx - y * roiW;
                area++;
                rowCounts[y]++;
                sumX += x;
                sumY += y;
                if (x < minX) minX = x;
                if (x > maxX) maxX = x;
                if (y < minY) minY = y;
                if (y > maxY) maxY = y;
                for (int dy = -1; dy <= 1; dy++) {
                    int ny = y + dy;
                    if (ny < 0 || ny >= roiH) continue;
                    for (int dx = -1; dx <= 1; dx++) {
                        if (dx == 0 && dy == 0) continue;
                        int nx = x + dx;
                        if (nx < 0 || nx >= roiW) continue;
                        int ni = ny * roiW + nx;
                        if (mask[ni] && !seen[ni]) {
                            seen[ni] = true;
                            stack[sp++] = ni;
                        }
                    }
                }
            }

            int bw = maxX - minX + 1;
            int bh = maxY - minY + 1;
            double normArea = area / screenArea;
            if (normArea < 0.00007 || normArea > 0.00022) continue;
            if (bw < 0.0065 * srcW || bw > 0.0135 * srcW) continue;
            if (bh < 0.017 * srcH || bh > 0.032 * srcH) continue;

            double cx = ((double) sumX / area + 0.5 + roiLeft) / srcW;
            double cy = ((double) sumY / area + 0.5 + roiTop) / srcH;
            if (Math.abs(cx - EXP_CX) > 0.0035) continue;
            if (Math.abs(cy - EXP_CY) > 0.003) continue;

            double fill = area / (double) (bw * bh);
            if (fill < 0.45 || fill > 0.85) continue;

            int third = Math.max(1, bh / 3);
            int topSum = 0, botSum = 0, topRows = 0, botRows = 0;
            for (int yy = minY; yy <= maxY; yy++) {
                if (yy - minY < third) {
                    topSum += rowCounts[yy];
                    topRows++;
                }
                if (maxY - yy < third) {
                    botSum += rowCounts[yy];
                    botRows++;
                }
            }
            double topAvg = topRows == 0 ? 0 : (double) topSum / topRows;
            double botAvg = botRows == 0 ? 0 : (double) botSum / botRows;
            if (botAvg <= topAvg * 1.5) continue;
            return true;
        }
        return false;
    }
}
