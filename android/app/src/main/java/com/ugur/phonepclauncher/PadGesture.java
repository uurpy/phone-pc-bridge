package com.ugur.phonepclauncher;

// Coordinates in screen pixels. Only the final lift can produce a click.
final class PadGesture {
    interface Output {
        void move(int dx, int dy);
        void scroll(int steps);
        void click(boolean right);
    }
    private final float threshold, slop, step;
    private final Output output;
    private long down;
    private float x, y, x2, y2, lastX, lastY, carryX, carryY, scroll;
    private boolean active, two, lifted, moved;

    PadGesture(float density, float touchSlop, Output output) {
        threshold = Math.min(3 * density, touchSlop);
        slop = touchSlop;
        step = 18 * density;
        this.output = output;
    }
    void begin(float px, float py, long time) {
        active = true;
        two = lifted = moved = false;
        down = time;
        x = lastX = px;
        y = lastY = py;
        carryX = carryY = scroll = 0;
    }
    void second(float ax, float ay, float bx, float by) {
        if (!active || two || lifted) { cancel(); return; }
        if (far(ax - x, ay - y, slop)) moved = true;
        two = true;
        x = ax; y = ay; x2 = bx; y2 = by;
        lastY = (ay + by) / 2;
    }
    private static boolean far(float dx, float dy, float limit) {
        return dx * dx + dy * dy > limit * limit;
    }
    void single(float px, float py) {
        if (!active) return;
        if (lifted) {
            if (far(px - x, py - y, slop)) moved = true;
            return;
        }
        if (two || (!moved && !far(px - x, py - y, threshold))) return;
        moved = true;
        carryX += (px - lastX) * 2.5f;
        carryY += (py - lastY) * 2.5f;
        lastX = px; lastY = py;
        int dx = Math.round(carryX), dy = Math.round(carryY);
        carryX -= dx; carryY -= dy;
        if (dx != 0 || dy != 0) output.move(dx, dy);
    }
    void pair(float ax, float ay, float bx, float by) {
        if (!active || !two || lifted) return;
        if (far(ax - x, ay - y, slop) || far(bx - x2, by - y2, slop)) moved = true;
        float center = (ay + by) / 2;
        scroll += center - lastY;
        lastY = center;
        int steps = (int)(scroll / step);
        if (steps != 0) {
            moved = true;
            scroll -= steps * step;
            output.scroll(steps);
        }
    }
    void lift(float px, float py) {
        if (!two) { cancel(); return; }
        lifted = true;
        x = px; y = py;
    }
    void end(float px, float py, long time) {
        single(px, py);
        boolean tap = active && !moved && time - down <= 300 && (!two || lifted);
        active = false;
        if (tap) output.click(two);
    }
    void cancel() { active = false; }
}
