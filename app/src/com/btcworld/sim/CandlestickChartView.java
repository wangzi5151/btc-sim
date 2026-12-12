package com.btcworld.sim;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.os.Handler;
import android.os.Looper;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;

import java.util.ArrayList;
import java.util.List;

/** 交易所风格K线图：蜡烛 + MA均线 + 成交量 + 最新价标签 + 十字光标 */
public class CandlestickChartView extends View {

    private static final int UP = 0xFF2EBD85;
    private static final int DOWN = 0xFFF6465D;
    private static final int GRID = 0xFF131A23;
    private static final int AXIS = 0xFF5A6474;
    private static final int MA7C = 0xFFF0B90B;
    private static final int MA25C = 0xFF8B5CF6;
    private static final int CROSS = 0xFF7A8699;

    private List<Candle> data = new ArrayList<>();

    private final Paint pFill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pStroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pGrid = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pText = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pTag = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pDash = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pBox = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path7 = new Path();
    private final Path path25 = new Path();
    private final RectF rect = new RectF();

    private float crossX = -1, crossY = -1;
    private boolean cross = false;
    // 当前绘制的价格映射参数
    private float cPadT, cPriceH;
    private double cMin, cMax, cRange;

    // 手势：拖动回看 / 双指缩放 / 长按十字光标
    private int offset = 0;              // 距最新K线的偏移根数（0 = 最新）
    private float zoom = 62f;            // 可见K线根数
    private float lastSlot = 10f;        // 上次绘制的单根宽度
    private float panAccum = 0;
    /** 最新收盘价的动画插值（让K线平滑走动而不是每秒跳一下） */
    private float animClose = Float.NaN;
    private int mode = MODE_NONE;
    private float lastX, lastY, lastDist;
    private final Handler gesture = new Handler(Looper.getMainLooper());
    private final Runnable longPress = new Runnable() {
        @Override public void run() {
            if (mode == MODE_NONE) {
                mode = MODE_CROSS;
                cross = true;
                crossX = lastX;
                crossY = lastY;
                invalidate();
            }
        }
    };

    private static final int MODE_NONE = 0;
    private static final int MODE_PAN = 1;
    private static final int MODE_CROSS = 2;
    private static final int MODE_SCROLL = 3;
    private static final int MODE_ZOOM = 4;

    private final int touchSlop;

    public CandlestickChartView(Context c) {
        this(c, null);
    }

    public CandlestickChartView(Context c, AttributeSet a) {
        super(c, a);
        touchSlop = ViewConfiguration.get(c).getScaledTouchSlop();
        pFill.setStyle(Paint.Style.FILL);
        pStroke.setStyle(Paint.Style.STROKE);
        pStroke.setStrokeWidth(dp(1));
        pGrid.setStyle(Paint.Style.STROKE);
        pGrid.setStrokeWidth(dp(1));
        pGrid.setColor(GRID);
        pText.setStyle(Paint.Style.FILL);
        pText.setTextSize(sp(9.5f));
        pTag.setStyle(Paint.Style.FILL);
        pDash.setStyle(Paint.Style.STROKE);
        pDash.setStrokeWidth(dp(1));
        pDash.setColor(CROSS);
        pDash.setPathEffect(new DashPathEffect(new float[]{dp(4), dp(4)}, 0));
        pBox.setStyle(Paint.Style.FILL);
        pBox.setColor(0xE60B0E11);
        setLayerType(LAYER_TYPE_SOFTWARE, null);
    }

    public void setData(List<Candle> d) {
        if (d != null) this.data = d;
        invalidate();
    }

    /** 切换币种/周期时复位视图：回到最新、恢复默认缩放、清除光标 */
    public void resetView() {
        offset = 0;
        panAccum = 0;
        zoom = 62f;
        cross = false;
        mode = MODE_NONE;
        invalidate();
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
        if (data == null || data.size() < 2) {
            pText.setColor(AXIS);
            pText.setTextAlign(Paint.Align.CENTER);
            cv.drawText("行情加载中…", w / 2, h / 2, pText);
            pText.setTextAlign(Paint.Align.LEFT);
            return;
        }
        stepAnim();

        float padL = dp(4), padR = dp(56), padT = dp(16), padB = dp(16);
        float cw = w - padL - padR;
        float ch = h - padT - padB;
        float volH = ch * 0.20f;
        float gap = dp(5);
        float priceH = ch - volH - gap;

        int total = data.size();
        int want = Math.round(zoom);
        int n = Math.min(total, Math.max(6, Math.min(want, 160)));   // 数据不足时以数据为准，防止越界
        if (offset > total - n) offset = Math.max(0, total - n);
        if (offset < 0) offset = 0;
        int end = total - offset;
        int start = end - n;
        if (start < 0) start = 0;
        if (start + n > total) n = total - start;                     // 双保险
        float slot = cw / n;
        lastSlot = slot;
        float bodyW = Math.max(dp(1.6f), slot * 0.62f);

        double[] ma7 = ma(data, 7);
        double[] ma25 = ma(data, 25);

        double min = Double.MAX_VALUE, max = -Double.MAX_VALUE, maxVol = 0;
        for (int i = start; i < start + n; i++) {
            Candle k = data.get(i);
            if (k.l < min) min = k.l;
            if (k.h > max) max = k.h;
            if (k.v > maxVol) maxVol = k.v;
            if (i < ma7.length && !Double.isNaN(ma7[i])) {
                if (ma7[i] < min) min = ma7[i];
                if (ma7[i] > max) max = ma7[i];
            }
            if (i < ma25.length && !Double.isNaN(ma25[i])) {
                if (ma25[i] < min) min = ma25[i];
                if (ma25[i] > max) max = ma25[i];
            }
        }
        if (maxVol <= 0) maxVol = 1;
        double range = max - min;
        if (range <= 0) range = Math.max(max * 0.002, 1e-9);
        min -= range * 0.07;
        max += range * 0.07;
        range = max - min;

        cPadT = padT;
        cPriceH = priceH;
        cMin = min;
        cMax = max;
        cRange = range;

        // 网格 + 右侧价格刻度
        pText.setTextAlign(Paint.Align.LEFT);
        for (int g = 0; g <= 4; g++) {
            float y = padT + priceH * g / 4f;
            cv.drawLine(padL, y, padL + cw, y, pGrid);
            double pv = max - range * g / 4.0;
            pText.setColor(AXIS);
            cv.drawText(Ui.price(pv), w - padR + dp(5), y + sp(3), pText);
        }

        // 时间刻度
        int step = Math.max(1, n / 6);
        boolean dayTf = MarketEngine.tfMs(MarketEngine.get().timeframe) >= 86400000L;
        pText.setTextAlign(Paint.Align.CENTER);
        for (int i = start; i < start + n; i += step) {
            float x = padL + (i - start + 0.5f) * slot;
            cv.drawLine(x, padT, x, padT + ch, pGrid);
            String t = dayTf
                    ? String.valueOf(android.text.format.DateFormat.format("MM-dd", data.get(i).t))
                    : Ui.timeHM(data.get(i).t);
            pText.setColor(AXIS);
            cv.drawText(t, x, h - dp(4), pText);
        }

        // 成交量
        float volBase = padT + priceH + gap + volH;
        for (int i = start; i < start + n; i++) {
            Candle k = data.get(i);
            float x = padL + (i - start + 0.5f) * slot;
            float bh = (float) (k.v / maxVol) * (volH - dp(2));
            pFill.setColor(k.c >= k.o ? 0x662EBD85 : 0x66F6465D);
            cv.drawRect(x - bodyW / 2, volBase - bh, x + bodyW / 2, volBase, pFill);
        }

        // 蜡烛（最新一根的收盘价做平滑插值）
        boolean animLast = offset == 0 && !Float.isNaN(animClose);
        for (int i = start; i < start + n; i++) {
            Candle k = data.get(i);
            float x = padL + (i - start + 0.5f) * slot;
            boolean isLast = animLast && i == data.size() - 1;
            double dc = isLast ? animClose : k.c;
            double dh = isLast ? Math.max(k.h, dc) : k.h;
            double dl = isLast ? Math.min(k.l, dc) : k.l;
            boolean up = dc >= k.o;
            int col = up ? UP : DOWN;
            pStroke.setColor(col);
            float yh = yOf(dh);
            float yl = yOf(dl);
            cv.drawLine(x, yh, x, yl, pStroke);
            float yo = yOf(k.o);
            float yc = yOf(dc);
            float top = Math.min(yo, yc);
            float bottom = Math.max(yo, yc);
            if (bottom - top < dp(1)) bottom = top + dp(1);
            pFill.setColor(col);
            cv.drawRect(x - bodyW / 2, top, x + bodyW / 2, bottom, pFill);
        }

        // 均线
        drawMa(cv, ma7, start, n, slot, padL, priceH, padT, max, range, MA7C, path7);
        drawMa(cv, ma25, start, n, slot, padL, priceH, padT, max, range, MA25C, path25);

        // 最新价虚线 + 标签（跟随插值动画）
        Candle last = data.get(data.size() - 1);
        double lastDraw = (offset == 0 && !Float.isNaN(animClose)) ? animClose : last.c;
        float ly = yOf(lastDraw);
        boolean lastUp = lastDraw >= last.o;
        pDash.setColor(lastUp ? UP : DOWN);
        cv.drawLine(padL, ly, padL + cw, ly, pDash);
        pTag.setColor(lastUp ? UP : DOWN);
        rect.set(w - padR + dp(1), ly - dp(8), w - dp(2), ly + dp(8));
        cv.drawRoundRect(rect, dp(3), dp(3), pTag);
        pText.setColor(Color.WHITE);
        pText.setTextAlign(Paint.Align.CENTER);
        pText.setTextSize(sp(9));
        cv.drawText(Ui.price(lastDraw), (w - padR + dp(1) + w - dp(2)) / 2, ly + sp(3.5f), pText);
        pText.setTextSize(sp(9.5f));

        // 均线图例
        pText.setTextAlign(Paint.Align.LEFT);
        double v7 = ma7[ma7.length - 1];
        double v25 = ma25[ma25.length - 1];
        String l7 = "MA7 " + (Double.isNaN(v7) ? "--" : Ui.price(v7));
        String l25 = "MA25 " + (Double.isNaN(v25) ? "--" : Ui.price(v25));
        pText.setColor(MA7C);
        cv.drawText(l7, padL + dp(3), padT + sp(10), pText);
        float off = padL + dp(3) + pText.measureText(l7) + dp(10);
        pText.setColor(MA25C);
        cv.drawText(l25, off, padT + sp(10), pText);

        // 回看状态提示（点按可返回最新）
        if (offset > 0) {
            pText.setTextSize(sp(9));
            String hint = "回看中 · 点按返回最新";
            float hw = pText.measureText(hint) + dp(12);
            rect.set(padL + cw - hw - dp(2), padT + dp(1), padL + cw - dp(2), padT + dp(15));
            pTag.setColor(0xCCF7931A);
            cv.drawRoundRect(rect, dp(3), dp(3), pTag);
            pText.setColor(Color.WHITE);
            pText.setTextAlign(Paint.Align.CENTER);
            cv.drawText(hint, rect.centerX(), padT + sp(10.5f), pText);
            pText.setTextSize(sp(9.5f));
        }

        // 十字光标
        if (cross && crossX >= padL && crossX <= padL + cw) {
            int idx = start + (int) ((crossX - padL) / slot);
            if (idx >= data.size()) idx = data.size() - 1;
            if (idx < 0) idx = 0;
            Candle k = data.get(idx);
            float sx = padL + (idx - start + 0.5f) * slot;

            pDash.setColor(CROSS);
            cv.drawLine(sx, padT, sx, padT + ch, pDash);
            float cy = Math.max(padT, Math.min(crossY, padT + priceH));
            cv.drawLine(padL, cy, padL + cw, cy, pDash);

            // 光标价格标签
            double pv = cMax - (cy - padT) / priceH * range;
            pTag.setColor(0xFF374151);
            rect.set(w - padR + dp(1), cy - dp(8), w - dp(2), cy + dp(8));
            cv.drawRoundRect(rect, dp(3), dp(3), pTag);
            pText.setColor(Color.WHITE);
            pText.setTextAlign(Paint.Align.CENTER);
            cv.drawText(Ui.price(pv), (w - padR + dp(1) + w - dp(2)) / 2, cy + sp(3.5f), pText);

            // OHLC 信息框
            double chg = k.o != 0 ? (k.c - k.o) / k.o * 100 : 0;
            String b1 = Ui.timeFull(k.t);
            String b2 = "开 " + Ui.price(k.o) + "   高 " + Ui.price(k.h);
            String b3 = "低 " + Ui.price(k.l) + "   收 " + Ui.price(k.c);
            String b4 = "涨跌 " + Ui.pct(chg);
            pText.setTextSize(sp(9));
            float bw = Math.max(Math.max(pText.measureText(b1), pText.measureText(b2)),
                    Math.max(pText.measureText(b3), pText.measureText(b4))) + dp(14);
            float bh = sp(11) * 4 + dp(10);
            float bx = padL + dp(4);
            float by = padT + sp(14) + dp(6);
            rect.set(bx, by, bx + bw, by + bh);
            cv.drawRoundRect(rect, dp(4), dp(4), pBox);
            pText.setTextAlign(Paint.Align.LEFT);
            pText.setColor(0xFF9CA3AF);
            cv.drawText(b1, bx + dp(7), by + sp(11), pText);
            pText.setColor(0xFFE5E7EB);
            cv.drawText(b2, bx + dp(7), by + sp(11) * 2, pText);
            cv.drawText(b3, bx + dp(7), by + sp(11) * 3, pText);
            pText.setColor(chg >= 0 ? UP : DOWN);
            cv.drawText(b4, bx + dp(7), by + sp(11) * 4, pText);
            pText.setTextSize(sp(9.5f));
        }
    }

    private float yOf(double p) {
        if (cRange <= 0) return cPadT;
        return cPadT + (float) ((cMax - p) / cRange) * cPriceH;
    }

    /** 最新收盘价向目标价缓动，驱动自身持续重绘直到收敛 */
    private void stepAnim() {
        float target = (float) data.get(data.size() - 1).c;
        if (Float.isNaN(animClose)) {
            animClose = target;
            return;
        }
        float diff = target - animClose;
        float eps = Math.max(1e-4f, Math.abs(target) * 1e-6f);
        if (Math.abs(diff) > eps) {
            animClose += diff * 0.30f;
            postInvalidateDelayed(50);
        } else {
            animClose = target;
        }
    }

    private void drawMa(Canvas cv, double[] ma, int start, int n, float slot, float padL,
                        float priceH, float padT, double fMax, double range, int color, Path path) {
        path.reset();
        boolean started = false;
        for (int i = start; i < start + n; i++) {
            if (i >= ma.length || Double.isNaN(ma[i])) continue;
            float x = padL + (i - start + 0.5f) * slot;
            float y = padT + (float) ((fMax - ma[i]) / range) * priceH;
            if (!started) {
                path.moveTo(x, y);
                started = true;
            } else path.lineTo(x, y);
        }
        if (!started) return;
        pStroke.setColor(color);
        pStroke.setStrokeWidth(dp(1.2f));
        cv.drawPath(path, pStroke);
        pStroke.setStrokeWidth(dp(1));
    }

    private static double[] ma(List<Candle> d, int p) {
        double[] out = new double[d.size()];
        double sum = 0;
        for (int i = 0; i < d.size(); i++) {
            sum += d.get(i).c;
            if (i >= p) sum -= d.get(i - p).c;
            out[i] = i >= p - 1 ? sum / p : Double.NaN;
        }
        return out;
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN: {
                mode = MODE_NONE;
                panAccum = 0;
                lastX = e.getX();
                lastY = e.getY();
                if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
                gesture.removeCallbacks(longPress);
                gesture.postDelayed(longPress, 420);
                return true;
            }
            case MotionEvent.ACTION_POINTER_DOWN: {
                if (e.getPointerCount() >= 2) {
                    gesture.removeCallbacks(longPress);
                    cross = false;
                    mode = MODE_ZOOM;
                    lastDist = pointerSpacing(e);
                }
                return true;
            }
            case MotionEvent.ACTION_MOVE: {
                if (mode == MODE_ZOOM) {
                    if (e.getPointerCount() >= 2) {
                        float d = pointerSpacing(e);
                        if (lastDist > 12 && d > 12) {
                            zoom = clampZoom(zoom * (lastDist / d));
                            lastDist = d;
                            invalidate();
                        }
                    }
                    return true;
                }
                float dx = e.getX() - lastX;
                float dy = e.getY() - lastY;
                if (mode == MODE_NONE) {
                    if (Math.abs(dx) > touchSlop && Math.abs(dx) > Math.abs(dy)) {
                        mode = MODE_PAN;
                        gesture.removeCallbacks(longPress);
                        panAccum = 0;
                    } else if (Math.abs(dy) > touchSlop) {
                        mode = MODE_SCROLL;
                        gesture.removeCallbacks(longPress);
                        cross = false;
                        if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(false);
                        invalidate();
                        return false;
                    } else {
                        lastX = e.getX();
                        lastY = e.getY();   // 长按定位跟随手指
                    }
                }
                if (mode == MODE_PAN) {
                    panAccum += dx;
                    if (lastSlot > 0) {
                        int maxOffset = Math.max(0, data.size() - Math.round(zoom));
                        while (panAccum >= lastSlot) {
                            if (offset < maxOffset) offset++;
                            panAccum -= lastSlot;
                        }
                        while (panAccum <= -lastSlot) {
                            if (offset > 0) offset--;
                            panAccum += lastSlot;
                        }
                    }
                    lastX = e.getX();
                    lastY = e.getY();
                    invalidate();
                    return true;
                }
                if (mode == MODE_CROSS) {
                    crossX = e.getX();
                    crossY = e.getY();
                    invalidate();
                    return true;
                }
                if (mode == MODE_SCROLL) return false;
                lastX = e.getX();
                lastY = e.getY();
                return true;
            }
            case MotionEvent.ACTION_POINTER_UP: {
                if (mode == MODE_ZOOM) mode = MODE_NONE;
                lastX = e.getX(e.getActionIndex() == 0 ? 1 : 0);
                lastY = e.getY(e.getActionIndex() == 0 ? 1 : 0);
                return true;
            }
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL: {
                gesture.removeCallbacks(longPress);
                boolean quickTap = mode == MODE_NONE
                        && e.getEventTime() - e.getDownTime() < 300;
                mode = MODE_NONE;
                cross = false;
                if (quickTap && offset > 0) {
                    offset = 0;
                    panAccum = 0;
                }
                invalidate();
                return true;
            }
        }
        return super.onTouchEvent(e);
    }

    private static float pointerSpacing(MotionEvent e) {
        float dx = e.getX(0) - e.getX(1);
        float dy = e.getY(0) - e.getY(1);
        return (float) Math.sqrt(dx * dx + dy * dy);
    }

    private static float clampZoom(float z) {
        return Math.max(12, Math.min(160, z));
    }
}
