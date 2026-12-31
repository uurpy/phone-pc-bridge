package com.ugur.phonepclauncher;

import android.content.Context;
import android.graphics.*;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.View;

public final class TouchSurface extends View {
    private final Paint ink = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path arrow = new Path();
    private final float d = getResources().getDisplayMetrics().density;
    private final float[] points = new float[4];
    private final RectF bounds = new RectF();
    private Shader wash;
    private int count;

    public TouchSurface(Context context, AttributeSet attrs) {
        super(context, attrs);
        ink.setStrokeJoin(Paint.Join.ROUND);
        ink.setStrokeCap(Paint.Cap.ROUND);
    }

    @Override protected void onSizeChanged(int w, int h, int oldW, int oldH) {
        bounds.set(d,d,w-d,h-d);
        wash = new LinearGradient(0,0,w,h,0xff302620,0xff1e1b19,Shader.TileMode.CLAMP);
        arrow.reset();
        arrow.moveTo(-9*d,-13*d);
        arrow.lineTo(12*d,1*d);
        arrow.lineTo(3*d,3*d);
        arrow.lineTo(-2*d,12*d);
        arrow.close();
    }

    void feedback(MotionEvent event) {
        int action = event.getActionMasked();
        count = 0;
        if (action != MotionEvent.ACTION_CANCEL && action != MotionEvent.ACTION_UP) {
            for (int i=0; i<event.getPointerCount() && count<2; i++) {
                if (action == MotionEvent.ACTION_POINTER_UP && i == event.getActionIndex()) continue;
                points[count*2] = event.getX(i);
                points[count*2+1] = event.getY(i);
                count++;
            }
        }
        postInvalidateOnAnimation();
    }

    @Override protected void onDraw(Canvas c) {
        ink.setStyle(Paint.Style.FILL);
        ink.setShader(wash);
        c.drawRoundRect(bounds,20*d,20*d,ink);
        ink.setShader(null);
        float cx = getWidth()/2f, cy = getHeight()/2f;
        ink.setColor(0x38e3c4a9);
        float gap=18*d;
        for (float x=cx-(int)((cx-gap)/gap)*gap; x<=getWidth()-gap; x+=gap)
            for (float y=cy-(int)((cy-gap)/gap)*gap; y<=getHeight()-gap; y+=gap)
                if ((x-cx)*(x-cx)+(y-cy)*(y-cy)>36*36*d*d) c.drawCircle(x,y,d,ink);
        ink.setStyle(Paint.Style.STROKE);
        ink.setStrokeWidth(d);
        ink.setColor(count>0 ? 0xffd9825b : 0xff584136);
        c.drawRoundRect(bounds,20*d,20*d,ink);
        c.drawCircle(cx,cy,26*d,ink);
        ink.setStrokeWidth(1.8f*d);
        ink.setColor(0xffefa47c);
        c.save();
        c.translate(cx,cy);
        c.drawPath(arrow,ink);
        c.restore();
        for (int i=0; i<count; i++) {
            float x=points[i*2], y=points[i*2+1];
            ink.setStyle(Paint.Style.FILL);
            ink.setColor(0x44ffa575);
            c.drawCircle(x,y,22*d,ink);
            ink.setStyle(Paint.Style.STROKE);
            ink.setColor(0xffffb88b);
            c.drawCircle(x,y,22*d,ink);
        }
    }
}
