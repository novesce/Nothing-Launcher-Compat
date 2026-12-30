// SPDX-License-Identifier: GPL-3.0-only
package local.port.motion;

public final class TestMotion {
    private static void require(boolean condition) {
        if (!condition) throw new AssertionError();
    }

    private static double response(double k, double t) {
        double x = Math.sqrt(k) * t;
        return 1 - (1 + x) * Math.exp(-x);
    }

    private static void check(int width, int height, int size, int x, int y, int hz) {
        LaunchFrame f = new LaunchFrame();
        float w = size, h = size, a = 1;
        for (int i = 0; i <= hz / 2 + 1; ++i) {
            float p = Math.min(1f, 2f * i / hz);
            f.update(p, x, y, size, size, width, height);
            double m = response(300, p * .5);
            require(Math.abs(f.cx - (x + (width/2.0 - x) * m)) < .2);
            require(Math.abs(f.cy - (y + (height/2.0 - y) * m)) < .2);
            require(f.width >= w && f.height >= h && f.width <= width && f.height <= height);
            require(f.alpha >= 0 && f.alpha <= a && f.recession >= .97f && f.recession <= 1f);
            if (p == 0) require(f.width == size && f.height == size && f.alpha == 1f);
            w = f.width;
            h = f.height;
            a = f.alpha;
        }
        require(w == width && h == height && a == 0);
    }

    public static void main(String[] args) {
        require(Springs.DURATION == 500);
        for (int hz : new int[]{30, 60, 90, 120, 144}) {
            check(720,1280,99,165,1044,hz);
            check(1080,2340,130,982,150,hz);
            check(2560,1600,145,126,1440,hz);
            check(4096,4096,256,200,200,hz);
        }
        System.out.println("Motion geometry and handoff checks passed.");
    }
}
