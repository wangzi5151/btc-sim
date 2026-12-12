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

    // 游戏模式效果（开仓时确定，随持仓生效）
    public int effect = 0;    // 0 普通 / 1 巴菲特 / 2 赌神·连跪 / 3 赌神·大赚
    public double target = 0; // 模式目标金额（USDT）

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

    /**
     * 净盈亏（显示与结算统一口径）= 毛盈亏 − 开仓费 − 平仓费，再按模式修正。
     * 持仓卡上显示的就是平仓时结算的数字，不存在"显示赚、结算亏"。
     */
    public double netPnl(double price) {
        double feeClose = price * size * TradeStore.FEE_RATE;
        return adjust(grossPnl(price) - feeOpen - feeClose);
    }

    /** 预估强平价（与引擎 -95% 保证金强平线一致） */
    public double liqPrice() {
        double m = 0.95 / Math.max(leverage, 1e-9);
        return side > 0 ? entry * (1 - m) : entry * (1 + m);
    }

    /**
     * 模式修正后的盈亏：行情数据保持真实，只对虚拟账户的盈亏结果按模式规则修正。
     * 修正量随持仓时间线性生效（30 秒内铺满），开仓瞬间不会出现突兀数字。
     */
    public double adjust(double raw) {
        double r = ramp();
        if (effect == 1) return Math.max(raw, target * r);          // 巴菲特：永远不亏
        if (effect == 2) return Math.min(raw, -target * r);         // 赌神：前4笔必亏
        if (effect == 3) return Math.max(raw, target * r);          // 赌神：第5笔必大赚
        return raw;
    }

    private double ramp() {
        long held = System.currentTimeMillis() - openTime;
        // 15 秒铺满、下限 0.2：持多久都至少兑现剧本的 20%，持有越久越接近完整目标
        if (held <= 0) return 0.2;
        return Math.max(0.2, Math.min(1.0, held / 15000.0));
    }

    /** 持仓卡上的模式角标文案，普通模式为空 */
    public String effectTag() {
        switch (effect) {
            case 1: return "巴菲护航 · ";
            case 2: return "赌神·连跪 · ";
            case 3: return "赌神·大赚 · ";
            default: return "";
        }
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
