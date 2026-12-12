package com.btcworld.sim;

/** 一笔虚拟持仓（开仓时 side=+1 多 / -1 空，平仓后写入 history） */
public class Position {
    public String symbol;
    public String base;
    public int side;          // +1 多, -1 空
    public double leverage;
    public double size;       // 基础币数量
    public double entry;      // 开仓价
    public double margin;     // 保证金
    public double feeOpen;    // 开仓手续费
    public long openTime;
    public double tp, sl;     // 止盈/止损价，0 = 未设置

    // 平仓后填充
    public boolean closed;
    public double closePrice;
    public double feeClose;
    public double pnl;        // 净盈亏 = 毛盈亏 - 开平手续费
    public double roe;        // 收益率
    public long closeTime;
    public String reason;     // 手动平仓 / 止盈 / 止损 / 强制平仓

    public double grossPnl(double mark) {
        return (mark - entry) * size * side;
    }

    /** 持仓中：浮盈浮亏（不含手续费，手续费已在余额中扣除） */
    public double unrealizedPnl(double mark) {
        return grossPnl(mark);
    }

    /** 已平仓：净盈亏 = 毛盈亏 - 开/平手续费 */
    public double realizedPnl(double mark) {
        return grossPnl(mark) - feeOpen - feeClose;
    }

    /** 预估强平价（与引擎 -95% 保证金强平线一致） */
    public double liqPrice() {
        double m = 0.95 / Math.max(leverage, 1e-9);
        return side > 0 ? entry * (1 - m) : entry * (1 + m);
    }

    public boolean hitTp(double price) {
        return tp > 0 && (side > 0 ? price >= tp : price <= tp);
    }

    public boolean hitSl(double price) {
        return sl > 0 && (side > 0 ? price <= sl : price >= sl);
    }

    public String openLabel() {
        return (side > 0 ? "开多" : "开空") + " " + base + "/USDT " + (int) leverage + "x";
    }
}
