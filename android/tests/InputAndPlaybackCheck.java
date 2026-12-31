package com.ugur.phonepclauncher;

public final class InputAndPlaybackCheck implements PadGesture.Output {
    private int dx, dy, wheel, left, right;
    public void move(int x, int y) { dx += x; dy += y; }
    public void scroll(int n) { wheel += n; }
    public void click(boolean r) { if (r) right++; else left++; }

    public static void main(String[] args) {
        InputAndPlaybackCheck out = new InputAndPlaybackCheck();
        PadGesture g = new PadGesture(1,8,out);
        g.begin(1,2,10); g.end(2,3,120);
        assert out.left == 1 && out.dx == 0;
        g.begin(1,2,10); g.single(11,6); g.end(11,6,120);
        assert out.dx == 25 && out.dy == 10 && out.left == 1;
        g.begin(1,2,10); g.second(1,2,12,22); g.lift(12,22); g.end(13,22,160);
        assert out.right == 1 && out.left == 1;
        g.begin(1,2,10); g.second(1,2,12,22); g.pair(1,38,12,58);
        g.lift(1,38); g.single(50,80); g.end(50,80,150);
        assert out.right == 1 && out.left == 1 && out.wheel == 2 && out.dx == 25;
        g.begin(1,2,10); g.second(1,2,12,22); g.pair(1,-16,12,4);
        g.lift(12,4); g.end(12,4,140);
        assert out.wheel == 1 && out.right == 1;
        g.begin(1,2,10); g.cancel(); g.end(1,2,90);
        g.begin(1,2,10); g.end(1,2,610);
        assert out.left == 1;
        MediaTimeline t = new MediaTimeline();
        t.update("a",10000,120000,true,0);
        assert t.position(1250) == 11250;
        t.update("a",10000,120000,true,2000);
        assert t.position(3000) == 13000;
        t.update("a",13700,120000,true,4000);
        assert t.position(4000) == 14000;
        t.update("a",14500,120000,false,4500);
        assert t.position(9000) == 14500;
        t.update("a",14500,120000,true,9000);
        assert t.position(10000) == 15500;
        t.update("a",4500,120000,true,11000);
        assert t.position(11000) == 4500;
        t.update("a",70000,120000,true,12000);
        assert t.position(12000) == 70000;
        t.update("b",0,2000,true,13000);
        assert t.position(13500) == 500 && t.position(16000) == 2000;
        assert t.keepDuringGap(15000) && !t.keepDuringGap(17000);
        t.update("",0,0,false,17500);
        assert !t.playing && t.duration == 0;
        System.out.println("Gesture and timeline checks passed");
    }
}
