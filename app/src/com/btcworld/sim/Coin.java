package com.btcworld.sim;

import java.util.ArrayList;

/** 一个交易对的行情状态 */
public class Coin {
    public final String symbol;   // BTCUSDT
    public final String base;     // BTC
    public final String name;     // 比特币
    public final String pair;     // BTC/USDT

    public double price;        // 显示价（UI/图表/盘口/PnL 使用；每秒向 targetPrice 平滑靠拢）
    public double targetPrice;  // 引擎目标价 = realPrice + modeOffset
    public double realPrice;    // 真实行情价（交易所原始数据）
    public double modeOffset;   // 模式演算偏移（USDT），无模式持仓时为 0

    public double open24, high24, low24, quoteVol, changePct;

    public ArrayList<Candle> candles = new ArrayList<>();

    /** 深度：[price, amount]，最佳价在前 */
    public double[][] bids = new double[0][2];
    public double[][] asks = new double[0][2];

    /** 最新成交（新→旧）：{price, qty, timeMs, side(1=主动买/0=主动卖)} */
    public final ArrayList<double[]> trades = new ArrayList<>();

    /** K线是否来自交易所拉取（false = 本地种子，切换币种时需对齐价位） */
    public boolean candlesFromFetch = false;

    public Coin(String symbol, String base, String name, double seed) {
        this.symbol = symbol;
        this.base = base;
        this.name = name;
        this.pair = base + "/USDT";
        this.price = seed;
        this.targetPrice = seed;
        this.realPrice = seed;
        this.open24 = seed;
        this.high24 = seed;
        this.low24 = seed;
        this.changePct = 0;
    }
}
