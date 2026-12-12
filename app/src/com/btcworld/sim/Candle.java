package com.btcworld.sim;

/** 单根K线 */
public class Candle {
    public long t;      // 开盘时间(ms)
    public double o, h, l, c, v;

    public Candle(long t, double o, double h, double l, double c, double v) {
        this.t = t;
        this.o = o;
        this.h = h;
        this.l = l;
        this.c = c;
        this.v = v;
    }
}
