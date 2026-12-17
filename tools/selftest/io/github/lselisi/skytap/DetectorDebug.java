package io.github.lselisi.skytap;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.Arrays;

public final class DetectorDebug {
    public static void main(String[] args) throws Exception {
        BufferedImage img = ImageIO.read(new File(args[0]));
        int w = img.getWidth(), h = img.getHeight();
        int left = (int) Math.floor(w * WhiteAnchorDetector.ROI_LEFT);
        int top = (int) Math.floor(h * WhiteAnchorDetector.ROI_TOP);
        int right = Math.min(w, (int) Math.ceil(w * WhiteAnchorDetector.ROI_RIGHT));
        int bottom = Math.min(h, (int) Math.ceil(h * WhiteAnchorDetector.ROI_BOTTOM));
        int rw = right - left, rh = bottom - top;
        int[] px = img.getRGB(left, top, rw, rh, null, 0, rw);
        System.out.println("img=" + w + "x" + h + " roi=(" + left + "," + top + ")-(" + right + "," + bottom + ") " + rw + "x" + rh + " type=" + img.getType());
        boolean[] mask = new boolean[rw * rh];
        for (int i = 0; i < mask.length; i++) {
            int p = px[i];
            int r = (p >> 16) & 255, g = (p >> 8) & 255, b = p & 255;
            int mn = Math.min(r, Math.min(g, b)), mx = Math.max(r, Math.max(g, b));
            mask[i] = mn >= 225 && mx - mn <= 32;
        }
        boolean[] seen = new boolean[mask.length];
        int[] stack = new int[mask.length];
        for (int st = 0; st < mask.length; st++) {
            if (!mask[st] || seen[st]) continue;
            int sp = 0; stack[sp++] = st; seen[st] = true;
            int area = 0, minX = rw, maxX = -1, minY = rh, maxY = -1;
            long sx = 0, sy = 0;
            int[] rc = new int[rh];
            while (sp > 0) {
                int idx = stack[--sp];
                int y = idx / rw, x = idx - y * rw;
                area++; rc[y]++; sx += x; sy += y;
                minX = Math.min(minX, x); maxX = Math.max(maxX, x);
                minY = Math.min(minY, y); maxY = Math.max(maxY, y);
                for (int dy = -1; dy <= 1; dy++) for (int dx = -1; dx <= 1; dx++) {
                    if (dx == 0 && dy == 0) continue;
                    int nx = x + dx, ny = y + dy;
                    if (nx < 0 || nx >= rw || ny < 0 || ny >= rh) continue;
                    int ni = ny * rw + nx;
                    if (mask[ni] && !seen[ni]) { seen[ni] = true; stack[sp++] = ni; }
                }
            }
            if (area >= 100) {
                int bw = maxX - minX + 1, bh = maxY - minY + 1;
                int third = Math.max(1, bh / 3);
                double topAvg = 0, botAvg = 0;
                for (int k = 0; k < third; k++) { topAvg += rc[minY + k]; botAvg += rc[maxY - k]; }
                topAvg /= third; botAvg /= third;
                System.out.printf("area=%d bbox=%dx%d cx=%.5f cy=%.5f fill=%.3f top=%.2f bot=%.2f normArea=%.7f match=%b%n",
                        area, bw, bh, ((double) sx / area + 0.5 + left) / w, ((double) sy / area + 0.5 + top) / h,
                        area / (double) (bw * bh), topAvg, botAvg, area / (double) (w * h),
                        WhiteAnchorDetector.matches(px, rw, rh, w, h, left, top));
            }
        }
    }
}
