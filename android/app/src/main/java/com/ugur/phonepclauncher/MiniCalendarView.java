package com.ugur.phonepclauncher;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.util.AttributeSet;
import android.view.View;

import java.util.Calendar;

/**
 * Compact Turkish mini monthly calendar inspired by wide desk-deck displays.
 * Starts weeks on Monday (Pt) and highlights the current day in copper terracotta.
 */
public class MiniCalendarView extends View {
    private static final String[] WEEKDAYS = {"Pt", "Sa", "Ça", "Pe", "Cu", "Ct", "Pa"};

    private final Paint headerPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint dayPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint weekendPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint dimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint todayBgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint todayTextPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF todayRect = new RectF();

    private int year = -1;
    private int month = -1;
    private int today = -1;

    public MiniCalendarView(Context context) {
        this(context, null);
    }

    public MiniCalendarView(Context context, AttributeSet attrs) {
        this(context, attrs, 0);
    }

    public MiniCalendarView(Context context, AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        headerPaint.setColor(0xFFA89E94);
        headerPaint.setTextAlign(Paint.Align.CENTER);
        headerPaint.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));

        dayPaint.setColor(0xFFF4EFE9);
        dayPaint.setTextAlign(Paint.Align.CENTER);

        weekendPaint.setColor(0xFFD9825B);
        weekendPaint.setTextAlign(Paint.Align.CENTER);

        dimPaint.setColor(0xFF564E48);
        dimPaint.setTextAlign(Paint.Align.CENTER);

        todayBgPaint.setColor(0xFFD9825B);
        todayTextPaint.setColor(0xFF120D0A);
        todayTextPaint.setTextAlign(Paint.Align.CENTER);
        todayTextPaint.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));

        refreshDate();
    }

    public void refreshDate() {
        Calendar cal = Calendar.getInstance();
        int newYear = cal.get(Calendar.YEAR);
        int newMonth = cal.get(Calendar.MONTH);
        int newToday = cal.get(Calendar.DAY_OF_MONTH);
        if (newYear != year || newMonth != month || newToday != today) {
            year = newYear;
            month = newMonth;
            today = newToday;
            invalidate();
        }
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float w = getWidth();
        float h = getHeight();
        if (w <= 0 || h <= 0) {
            return;
        }

        float padX = w * 0.02f;
        float cellW = (w - padX * 2f) / 7f;
        int totalRows = 7; // 1 header + 6 weeks
        float cellH = h / totalRows;
        float textSize = Math.max(10f, Math.min(cellW * 0.42f, cellH * 0.56f));
        headerPaint.setTextSize(textSize * 0.85f);
        dayPaint.setTextSize(textSize);
        weekendPaint.setTextSize(textSize);
        dimPaint.setTextSize(textSize * 0.94f);
        todayTextPaint.setTextSize(textSize);

        float textOffset = (dayPaint.descent() + dayPaint.ascent()) * 0.5f;

        // Weekday headers
        float headerY = cellH * 0.5f - (headerPaint.descent() + headerPaint.ascent()) * 0.5f;
        for (int c = 0; c < 7; c++) {
            float cx = padX + cellW * (c + 0.5f);
            canvas.drawText(WEEKDAYS[c], cx, headerY, headerPaint);
        }

        Calendar first = Calendar.getInstance();
        first.set(year, month, 1);
        int dayOfWeek = first.get(Calendar.DAY_OF_WEEK); // Sun=1 .. Sat=7
        int leading = (dayOfWeek + 5) % 7; // Mon=0 .. Sun=6
        int daysInMonth = first.getActualMaximum(Calendar.DAY_OF_MONTH);

        Calendar prev = (Calendar) first.clone();
        prev.add(Calendar.MONTH, -1);
        int daysInPrev = prev.getActualMaximum(Calendar.DAY_OF_MONTH);

        float pillW = Math.min(cellW * 0.86f, cellH * 1.15f);
        float pillH = Math.min(cellH * 0.82f, cellW * 0.86f);
        float corner = Math.min(pillW, pillH) * 0.28f;

        for (int slot = 0; slot < 42; slot++) {
            int row = 1 + slot / 7;
            int col = slot % 7;
            float cx = padX + cellW * (col + 0.5f);
            float cy = cellH * (row + 0.5f);
            int dayNum;
            boolean inMonth;
            if (slot < leading) {
                dayNum = daysInPrev - leading + 1 + slot;
                inMonth = false;
            } else if (slot < leading + daysInMonth) {
                dayNum = slot - leading + 1;
                inMonth = true;
            } else {
                dayNum = slot - leading - daysInMonth + 1;
                inMonth = false;
            }
            String label = String.valueOf(dayNum);
            if (inMonth && dayNum == today) {
                todayRect.set(cx - pillW * 0.5f, cy - pillH * 0.5f,
                        cx + pillW * 0.5f, cy + pillH * 0.5f);
                canvas.drawRoundRect(todayRect, corner, corner, todayBgPaint);
                canvas.drawText(label, cx, cy - textOffset, todayTextPaint);
            } else if (!inMonth) {
                canvas.drawText(label, cx, cy - textOffset, dimPaint);
            } else if (col >= 5) {
                canvas.drawText(label, cx, cy - textOffset, weekendPaint);
            } else {
                canvas.drawText(label, cx, cy - textOffset, dayPaint);
            }
        }
    }
}
