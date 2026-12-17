package io.github.lselisi.skytap;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.File;

public final class DetectorSelfTest {
    public static void main(String[] args) throws Exception {
        int failed = 0;
        for (String a : args) {
            boolean expectPass = true;
            String path = a;
            if (a.startsWith("+") || a.startsWith("-")) {
                expectPass = a.charAt(0) == '+';
                path = a.substring(1);
            }
            BufferedImage img = ImageIO.read(new File(path));
            if (img == null) {
                System.out.println("READ_FAIL " + path);
                failed++;
                continue;
            }
            int w = img.getWidth();
            int h = img.getHeight();
            int left = (int) Math.floor(w * WhiteAnchorDetector.ROI_LEFT);
            int top = (int) Math.floor(h * WhiteAnchorDetector.ROI_TOP);
            int right = Math.min(w, (int) Math.ceil(w * WhiteAnchorDetector.ROI_RIGHT));
            int bottom = Math.min(h, (int) Math.ceil(h * WhiteAnchorDetector.ROI_BOTTOM));
            int rw = right - left;
            int rh = bottom - top;
            int[] px = img.getRGB(left, top, rw, rh, null, 0, rw);
            boolean pass = WhiteAnchorDetector.matches(px, rw, rh, w, h, left, top);
            boolean ok = pass == expectPass;
            if (!ok) failed++;
            System.out.println((ok ? "OK   " : "FAIL ") + (pass ? "PASS " : "DENY ")
                    + w + "x" + h + " " + new File(path).getName() + " expect=" + expectPass);
        }
        System.out.println(failed == 0 ? "ALL_OK" : ("FAILED=" + failed));
        if (failed != 0) System.exit(1);
    }
}
