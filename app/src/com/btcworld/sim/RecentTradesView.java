package com.btcworld.sim;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.util.AttributeSet;
import android.view.View;

/** 最新成交（逐笔成交流） */
public class RecentTradesView extends View {

    private static final int BUY = 0xFF2EBD85;
    private static final int SELL = 0xFFF6465D;
    private static final int TEXT = 0xFFEAECEF;
    private static final int SUB = 0xFF8A94A6;
    private static final int FAINT = 0xFF5A6474;
    private static final int ROWS = 8;

    private final Paint pText = new Paint(Paint.ANTI_ALIAS_FLAG);

    public RecentTradesView(Context c) {
        this(c, null);
    }

    public RecentTradesView(Context c, AttributeSet a) {
        super(c, a);
        pText.setStyle(Paint.Style.FILL);
        pText.setTextSize(sp(10));
    }

    private float dp(float v) {
        return v * getResources().getDisplayMetrics().density;
    }

    private float sp(float v) {
        return v * getResources().getDisplayMetrics().scaledDensity;
    }

    @Override
    protected void onDraw(Canvas cv) {
        float w = getWidth(), h = getHeight();
        if (w < 40 || h < 40) return;

        int rows = ROWS + 1;
        float rowH = h / rows;
        float padL = dp(8), padPrice = w * 0.62f, padR = w - dp(8);

        // 表头
        pText.setTextSize(sp(9));
        pText.setColor(FAINT);
        pText.setTextAlign(Paint.Align.LEFT);
        cv.drawText("时间", padL, rowH * 0.66f, pText);
        pText.setTextAlign(Paint.Align.RIGHT);
        cv.drawText("价格", padPrice, rowH * 0.66f, pText);
        cv.drawText("数量", padR, rowH * 0.66f, pText);
        pText.setTextSize(sp(10));

        Coin c = MarketEngine.get().selected;
        if (c == null || c.trades.isEmpty()) {
            pText.setColor(FAINT);
            pText.setTextAlign(Paint.Align.CENTER);
            cv.drawText("成交数据加载中…", w / 2, h / 2 + rowH / 2, pText);
            return;
        }

        int n = Math.min(ROWS, c.trades.size());
        for (int i = 0; i < n; i++) {
            double[] t = c.trades.get(i);
            boolean buy = t[3] > 0.5;
            float top = rowH * (i + 1);
            float baseline = top + rowH * 0.68f;

            pText.setTextAlign(Paint.Align.LEFT);
            pText.setColor(SUB);
            cv.drawText(Ui.timeHMS((long) t[2]), padL, baseline, pText);

            pText.setTextAlign(Paint.Align.RIGHT);
            pText.setColor(buy ? BUY : SELL);
            cv.drawText(Ui.price(t[0]), padPrice, baseline, pText);

            pText.setColor(TEXT);
            cv.drawText(Ui.qty(t[1]), padR, baseline, pText);
        }
    }
}
