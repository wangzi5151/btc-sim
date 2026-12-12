package com.btcworld.sim;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.View;

/** 买卖五档深度（盘口）：卖单在上、买单在下，带累计深度条与价差 */
public class OrderBookView extends View {

    private static final int UP = 0xFF2EBD85;
    private static final int DOWN = 0xFFF6465D;
    private static final int TEXT = 0xFFEAECEF;
    private static final int SUB = 0xFF8A94A6;
    private static final int FAINT = 0xFF5A6474;
    private static final int GRID = 0xFF131A23;

    private static final int LEVELS = 7;

    private final Paint pText = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pBar = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pRect = new Paint(Paint.ANTI_ALIAS_FLAG);

    /** 深度条宽度插值状态（0..1 归一化） */
    private float[] animAsk = new float[0];
    private float[] animBid = new float[0];

    public OrderBookView(Context c) {
        this(c, null);
    }

    public OrderBookView(Context c, AttributeSet a) {
        super(c, a);
        pText.setStyle(Paint.Style.FILL);
        pText.setTextSize(sp(10));
        pBar.setStyle(Paint.Style.FILL);
        pRect.setStyle(Paint.Style.FILL);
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

        MarketEngine eng = MarketEngine.get();
        Coin c = eng.selected;
        double[][] asks = c == null ? null : c.asks;
        double[][] bids = c == null ? null : c.bids;

        int askN = asks == null ? 0 : Math.min(LEVELS, asks.length);
        int bidN = bids == null ? 0 : Math.min(LEVELS, bids.length);

        int rows = 1 + LEVELS + 1 + LEVELS;   // 表头 + 卖 + 价差 + 买
        float rowH = h / rows;
        float padL = dp(8), padRAmount = w * 0.60f, padRTotal = w - dp(8);

        // 表头
        pText.setColor(FAINT);
        pText.setTextSize(sp(9));
        pText.setTextAlign(Paint.Align.LEFT);
        cv.drawText("价格(USDT)", padL, rowH * 0.66f, pText);
        pText.setTextAlign(Paint.Align.RIGHT);
        cv.drawText("数量", padRAmount - dp(10), rowH * 0.66f, pText);
        cv.drawText("金额", padRTotal, rowH * 0.66f, pText);
        pText.setTextSize(sp(10));

        if (askN == 0 && bidN == 0) {
            pText.setColor(FAINT);
            pText.setTextAlign(Paint.Align.CENTER);
            cv.drawText("深度数据加载中…", w / 2, h / 2, pText);
            return;
        }

        // 累计量（用于深度条）
        double askCum[] = new double[Math.max(askN, 1)];
        double askMax = 0;
        for (int i = 0; i < askN; i++) {
            askCum[i] = (i == 0 ? 0 : askCum[i - 1]) + asks[i][1];
            askMax = askCum[i];
        }
        double bidCum[] = new double[Math.max(bidN, 1)];
        double bidMax = 0;
        for (int i = 0; i < bidN; i++) {
            bidCum[i] = (i == 0 ? 0 : bidCum[i - 1]) + bids[i][1];
            bidMax = bidCum[i];
        }
        double bothMax = Math.max(askMax, bidMax);

        // 深度条宽度缓动
        boolean moving = false;
        if (animAsk.length != askN) animAsk = new float[askN];
        if (animBid.length != bidN) animBid = new float[bidN];
        for (int i = 0; i < askN; i++) {
            float t = bothMax > 0 ? (float) (askCum[i] / bothMax) : 0;
            float d = t - animAsk[i];
            if (Math.abs(d) > 0.003f) { animAsk[i] += d * 0.32f; moving = true; }
            else animAsk[i] = t;
        }
        for (int i = 0; i < bidN; i++) {
            float t = bothMax > 0 ? (float) (bidCum[i] / bothMax) : 0;
            float d = t - animBid[i];
            if (Math.abs(d) > 0.003f) { animBid[i] += d * 0.32f; moving = true; }
            else animBid[i] = t;
        }

        // 卖单（自高向低，最低价贴近价差行）
        for (int r = 0; r < LEVELS; r++) {
            int i = LEVELS - 1 - r;          // 显示顺序：最上面是最高价
            float top = rowH * (1 + r);
            if (i >= askN) continue;
            double price = asks[i][0], amt = asks[i][1];
            drawLevel(cv, w, top, rowH, price, amt, price * amt,
                    animAsk[i], DOWN, padL, padRAmount, padRTotal);
        }

        // 价差行
        float spTop = rowH * (1 + LEVELS);
        pRect.setColor(0x14131A23);
        cv.drawRect(0, spTop, w, spTop + rowH, pRect);
        if (askN > 0 && bidN > 0) {
            double spread = asks[0][0] - bids[0][0];
            double mid = (asks[0][0] + bids[0][0]) / 2;
            double spPct = mid > 0 ? spread / mid * 100 : 0;
            pText.setColor(SUB);
            pText.setTextAlign(Paint.Align.LEFT);
            cv.drawText("价差 " + Ui.price(spread) + " (" + String.format(java.util.Locale.US, "%.3f%%", spPct) + ")",
                    padL, spTop + rowH * 0.66f, pText);
            pText.setTextAlign(Paint.Align.RIGHT);
            pText.setColor(TEXT);
            cv.drawText(Ui.price(mid), padRTotal, spTop + rowH * 0.66f, pText);
        }

        // 买单（自高向低）
        for (int r = 0; r < LEVELS; r++) {
            int i = r;
            float top = rowH * (2 + LEVELS + r);
            if (i >= bidN) continue;
            double price = bids[i][0], amt = bids[i][1];
            drawLevel(cv, w, top, rowH, price, amt, price * amt,
                    animBid[i], UP, padL, padRAmount, padRTotal);
        }

        if (moving) postInvalidateDelayed(50);
    }

    private void drawLevel(Canvas cv, float w, float top, float rowH,
                           double price, double amt, double total,
                           float depth, int color,
                           float padL, float padRAmount, float padRTotal) {
        // 深度条（从右往左）
        if (depth > 0) {
            float bw = depth * w;
            pBar.setColor(UP == color ? 0x262EBD85 : 0x26F6465D);
            cv.drawRect(w - bw, top, w, top + rowH, pBar);
        }
        float baseline = top + rowH * 0.68f;

        pText.setTextAlign(Paint.Align.LEFT);
        pText.setColor(color);
        cv.drawText(Ui.price(price), padL, baseline, pText);

        pText.setTextAlign(Paint.Align.RIGHT);
        pText.setColor(TEXT);
        cv.drawText(Ui.qty(amt), padRAmount - dp(10), baseline, pText);

        pText.setColor(SUB);
        cv.drawText(Ui.compact(total), padRTotal, baseline, pText);
    }
}
