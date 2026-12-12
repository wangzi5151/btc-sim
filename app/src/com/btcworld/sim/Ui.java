package com.btcworld.sim;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/** 数字格式化工具 */
public final class Ui {
    private Ui() {}

    /** 价格：按量级取小数位 */
    public static String price(double p) {
        if (Double.isNaN(p) || Double.isInfinite(p)) return "--";
        int d;
        double a = Math.abs(p);
        if (a >= 100) d = 2;
        else if (a >= 1) d = 4;
        else if (a >= 0.01) d = 5;
        else d = 6;
        return group(p, d);
    }

    /** 数量（币） */
    public static String qty(double q) {
        double a = Math.abs(q);
        int d = a >= 1 ? 4 : (a >= 0.001 ? 6 : 8);
        return group(q, d);
    }

    /** 金额（USDT） */
    public static String usdt(double v) {
        return group(v, 2);
    }

    /** 带符号金额 */
    public static String signed(double v) {
        return (v >= 0 ? "+" : "-") + group(Math.abs(v), 2);
    }

    /** 带符号百分比 */
    public static String pct(double v) {
        return (v >= 0 ? "+" : "") + String.format(Locale.US, "%.2f%%", v);
    }

    public static String group(double v, int decimals) {
        String s = String.format(Locale.US, "%,." + decimals + "f", v);
        return s;
    }

    public static String compact(double v) {
        double a = Math.abs(v);
        if (a >= 1e9) return String.format(Locale.US, "%.2f亿", v / 1e8);
        if (a >= 1e8) return String.format(Locale.US, "%.2f亿", v / 1e8);
        if (a >= 1e4) return String.format(Locale.US, "%.2f万", v / 1e4);
        return group(v, 2);
    }

    private static final SimpleDateFormat HM = new SimpleDateFormat("HH:mm", Locale.US);
    private static final SimpleDateFormat HMS = new SimpleDateFormat("HH:mm:ss", Locale.US);
    private static final SimpleDateFormat MDHM = new SimpleDateFormat("MM-dd HH:mm", Locale.US);

    public static String timeHM(long ms) {
        synchronized (HM) { return HM.format(new Date(ms)); }
    }

    public static String timeHMS(long ms) {
        synchronized (HMS) { return HMS.format(new Date(ms)); }
    }

    public static String timeFull(long ms) {
        synchronized (MDHM) { return MDHM.format(new Date(ms)); }
    }
}
