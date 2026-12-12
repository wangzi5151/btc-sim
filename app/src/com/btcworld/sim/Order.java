package com.btcworld.sim;

/** 一笔限价委托（成交后转为持仓） */
public class Order {
    public String symbol;
    public String base;
    public int side;          // +1 买入开多, -1 卖出开空
    public double leverage;
    public double margin;     // 保证金（已冻结）
    public double fee;        // 手续费（已冻结）
    public double limitPrice;
    public double tp, sl;     // 随委托带入的止盈/止损价，0 = 不设
    public long time;

    public double notional() {
        return margin * leverage;
    }

    public double qty() {
        return limitPrice > 0 ? notional() / limitPrice : 0;
    }

    public String label() {
        return (side > 0 ? "买入开多" : "卖出开空") + " " + base + "/USDT " + (int) leverage + "x";
    }
}
