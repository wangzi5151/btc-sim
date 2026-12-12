package com.btcworld.sim;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/** 虚拟资金账户：余额、限价委托、持仓、历史记录，持久化到 SharedPreferences */
public class TradeStore {

    public static final double START_BALANCE = 100000;
    public static final double MIN_MARGIN = 5;
    public static final double FEE_RATE = 0.0005;   // 0.05% taker
    public static final int MAX_HISTORY = 80;

    // 游戏模式
    public static final int MODE_NORMAL = 0;    // 普通：按行情盈亏
    public static final int MODE_BUFFETT = 1;   // 巴菲特：只要投就必赚
    public static final int MODE_GAMBLER = 2;   // 赌神：连跪4次，第5次大赚

    private static TradeStore instance;

    public static TradeStore get(Context c) {
        if (instance == null) instance = new TradeStore(c.getApplicationContext());
        return instance;
    }

    public double balance = START_BALANCE;
    public double totalRealized = 0;
    public int liquidateCount = 0;
    public int mode = MODE_NORMAL;
    public int gamblerSeq = 0;                 // 赌神模式开仓序号（5 笔一循环）
    public final ArrayList<Position> open = new ArrayList<>();
    public final ArrayList<Position> history = new ArrayList<>();
    public final ArrayList<Order> orders = new ArrayList<>();
    private final Random rnd = new Random();

    /** 数据变更计数（UI 用它判断是否需要重建列表） */
    public int version = 0;

    private final SharedPreferences sp;

    private TradeStore(Context c) {
        sp = c.getSharedPreferences("btc_sim_account", Context.MODE_PRIVATE);
        load();
    }

    private void touch() {
        version++;
        save();
    }

    /** 按模式给持仓分配盈亏规则（纯函数，可单测）：seq 用于赌神 5 笔循环 */
    public static void assignEffectStatic(Position p, int mode, int seq, long seed) {
        if (mode == MODE_BUFFETT) {
            p.effect = 1;
            p.target = p.margin * (0.03 + 0.05 * hash01(seed));      // 至少 +3%~8% 保证金
        } else if (mode == MODE_GAMBLER) {
            if (seq % 5 == 0) {
                p.effect = 3;
                p.target = p.margin * (1.2 + 1.8 * hash01(seed));    // 大赚 +120%~300%
            } else {
                p.effect = 2;
                p.target = p.margin * (0.10 + 0.20 * hash01(seed));  // 必亏 -10%~30%
            }
        } else {
            p.effect = 0;
            p.target = 0;
        }
    }

    private static double hash01(long v) {
        long x = v * 6364136223846793005L + 1442695040888963407L;
        return ((x >>> 11) & 0xFFFFFL) / (double) 0xFFFFFL;
    }

    private void assignEffect(Position p) {
        if (mode == MODE_GAMBLER) {
            gamblerSeq++;
            assignEffectStatic(p, MODE_GAMBLER, gamblerSeq, p.openTime);
        } else {
            assignEffectStatic(p, mode, 0, p.openTime);
        }
    }

    /** 模式切换即时作用于全部已持仓：切回普通 = 全部清零演算，数值立即回归真实 */
    public void applyModeToOpen() {
        int seq = gamblerSeq;
        for (Position p : open) {
            if (mode == MODE_GAMBLER) {
                seq++;
                assignEffectStatic(p, MODE_GAMBLER, seq, p.openTime);
            } else {
                assignEffectStatic(p, mode, 0, p.openTime);
            }
        }
        gamblerSeq = seq;
        touch();
    }

    /** 该交易对的模式演算权重：>0 助涨、<0 助跌、0 无（按目标/保证金折算强度） */
    public double biasFor(String symbol) {
        return biasOf(open, symbol);
    }

    /** 纯函数版本（便于单测）：方向 = (连跪单反向、必赚单顺向) × 多空符号 × 强度 */
    public static double biasOf(List<Position> open, String symbol) {
        double sum = 0;
        for (Position p : open) {
            if (p.effect == 0 || !p.symbol.equals(symbol)) continue;
            double dir = (p.effect == 2) ? -p.side : p.side;   // 连跪单反向，必赚单顺向
            double w = Math.min(1.0, p.target / Math.max(p.margin, 1e-6));
            sum += dir * w;
        }
        return sum;
    }

    // ---------------------------------------------------------------- 估值

    public double marginUsed() {
        double m = 0;
        for (Position p : open) m += p.margin;
        return m;
    }

    public double marginFrozen() {
        double m = 0;
        for (Order o : orders) m += o.margin + o.fee;
        return m;
    }

    public double available() {
        return balance;
    }

    public double floatPnl() {
        double v = 0;
        for (Position p : open) {
            Coin c = MarketEngine.get().bySymbol(p.symbol);
            if (c != null) v += p.netPnl(c.price);
        }
        return v;
    }

    public double equity() {
        return balance + marginUsed() + floatPnl();
    }

    public int pendingCount() {
        return orders.size() + open.size();
    }

    /** 已平仓统计：{笔数, 胜率%} */
    public double[] stats() {
        int n = history.size();
        if (n == 0) return new double[]{0, 0};
        int win = 0;
        for (Position p : history) if (p.pnl > 0) win++;
        return new double[]{n, win * 100.0 / n};
    }

    // ---------------------------------------------------------------- 市价开仓

    /** 市价开仓；成功返回 null，失败返回错误文案 */
    public String open(Coin c, int side, double leverage, double margin, double price, double tp, double sl) {
        if (c == null) return "行情未就绪";
        if (price <= 0) return "价格异常";
        if (margin < MIN_MARGIN) return "保证金最低 " + (int) MIN_MARGIN + " USDT";
        double fee = margin * leverage * FEE_RATE;
        if (margin + fee > balance + 1e-6) return "可用余额不足";

        balance -= margin + fee;
        Position p = new Position();
        p.symbol = c.symbol;
        p.base = c.base;
        p.side = side;
        p.leverage = leverage;
        p.margin = margin;
        p.feeOpen = fee;
        p.entry = price;
        p.size = margin * leverage / price;
        p.openTime = System.currentTimeMillis();
        p.tp = tp;
        p.sl = sl;
        assignEffect(p);
        open.add(p);
        touch();
        return null;
    }

    // ---------------------------------------------------------------- 限价委托

    /** 限价委托（冻结保证金与手续费）；成功返回 null */
    public String placeOrder(Coin c, int side, double leverage, double margin,
                             double limitPrice, double tp, double sl) {
        if (c == null) return "行情未就绪";
        if (limitPrice <= 0) return "委托价格无效";
        if (margin < MIN_MARGIN) return "保证金最低 " + (int) MIN_MARGIN + " USDT";
        double fee = margin * leverage * FEE_RATE;
        if (margin + fee > balance + 1e-6) return "可用余额不足";

        balance -= margin + fee;
        Order o = new Order();
        o.symbol = c.symbol;
        o.base = c.base;
        o.side = side;
        o.leverage = leverage;
        o.margin = margin;
        o.fee = fee;
        o.limitPrice = limitPrice;
        o.tp = tp;
        o.sl = sl;
        o.time = System.currentTimeMillis();
        orders.add(o);
        touch();
        return null;
    }

    /** 撤单，返还冻结资金 */
    public void cancel(Order o) {
        if (orders.remove(o)) {
            balance += o.margin + o.fee;
            touch();
        }
    }

    /** 检查限价委托是否触发成交，返回成交的委托 */
    public ArrayList<Order> checkOrders() {
        ArrayList<Order> filled = new ArrayList<>();
        for (Order o : new ArrayList<>(orders)) {
            Coin c = MarketEngine.get().bySymbol(o.symbol);
            if (c == null) continue;
            boolean hit = o.side > 0 ? c.price <= o.limitPrice : c.price >= o.limitPrice;
            if (!hit) continue;
            orders.remove(o);
            Position p = new Position();
            p.symbol = o.symbol;
            p.base = o.base;
            p.side = o.side;
            p.leverage = o.leverage;
            p.margin = o.margin;
            p.feeOpen = o.fee;
            p.entry = o.limitPrice;
            p.size = o.notional() / o.limitPrice;
            p.openTime = System.currentTimeMillis();
            p.tp = o.tp;
            p.sl = o.sl;
            assignEffect(p);
            open.add(p);
            filled.add(o);
        }
        if (!filled.isEmpty()) touch();
        return filled;
    }

    // ---------------------------------------------------------------- 止盈止损 / 强平

    /** 检查止盈止损，返回被触发的持仓 */
    public ArrayList<Position> checkTpSl() {
        ArrayList<Position> hit = new ArrayList<>();
        for (Position p : new ArrayList<>(open)) {
            Coin c = MarketEngine.get().bySymbol(p.symbol);
            if (c == null) continue;
            if (p.hitTp(c.price) || p.hitSl(c.price)) {
                boolean tp = p.hitTp(c.price);
                close(p, c.price, tp ? "止盈" : "止损");
                hit.add(p);
            }
        }
        return hit;
    }

    /** 检查强平，返回被强平的持仓（模式保底的持仓不会被强平） */
    public ArrayList<Position> checkLiquidation() {
        ArrayList<Position> hit = new ArrayList<>();
        for (Position p : new ArrayList<>(open)) {
            Coin c = MarketEngine.get().bySymbol(p.symbol);
            if (c == null) continue;
            if (p.netPnl(c.price) <= -p.margin * 0.95) {
                close(p, c.price, "强平");
                liquidateCount++;
                hit.add(p);
            }
        }
        return hit;
    }

    /** 设置/清除持仓的止盈止损（tp、sl 传 0 表示清除） */
    public void setTpSl(Position p, double tp, double sl) {
        p.tp = tp;
        p.sl = sl;
        touch();
    }

    // ---------------------------------------------------------------- 平仓

    /** 平仓入账金额（纯函数，便于单测）= 保证金 + 开仓费 + 净盈亏
     *  开仓费在开仓时已从余额扣除，这里返还，避免重复扣费 */
    public static double settleCredit(Position p, double price) {
        return p.margin + p.feeOpen + p.netPnl(price);
    }

    /** 平仓，返回净盈亏（与持仓卡显示同一公式） */
    public double close(Position p, double price, String reason) {
        double fee = price * p.size * FEE_RATE;
        p.feeClose = fee;
        p.closePrice = price;
        p.pnl = p.netPnl(price);                     // 与持仓卡显示完全一致
        p.roe = p.margin > 0 ? p.pnl / p.margin * 100 : 0;
        p.closeTime = System.currentTimeMillis();
        p.closed = true;
        p.reason = reason;

        balance += settleCredit(p, price);           // 返还保证金 + 开仓费 + 净盈亏
        totalRealized += p.pnl;
        open.remove(p);
        history.add(0, p);
        while (history.size() > MAX_HISTORY) history.remove(history.size() - 1);
        touch();
        return p.pnl;
    }

    /** 重置模拟账户（保留当前模式选择，清空赌神循环计数） */
    public void reset() {
        balance = START_BALANCE;
        totalRealized = 0;
        liquidateCount = 0;
        gamblerSeq = 0;
        open.clear();
        orders.clear();
        history.clear();
        touch();
    }

    // ---------------------------------------------------------------- 持久化

    public void save() {
        try {
            JSONObject o = new JSONObject();
            o.put("balance", balance);
            o.put("realized", totalRealized);
            o.put("liq", liquidateCount);
            o.put("mode", mode);
            o.put("gseq", gamblerSeq);
            o.put("open", arrOpen());
            o.put("history", arrHistory());
            o.put("orders", arrOrders());
            sp.edit().putString("data", o.toString()).apply();
        } catch (Exception ignore) {
        }
    }

    private JSONArray arrOpen() throws Exception {
        JSONArray a = new JSONArray();
        for (Position p : open) a.put(posJson(p, false));
        return a;
    }

    private JSONArray arrHistory() throws Exception {
        JSONArray a = new JSONArray();
        for (Position p : history) a.put(posJson(p, true));
        return a;
    }

    private JSONArray arrOrders() throws Exception {
        JSONArray a = new JSONArray();
        for (Order o : orders) {
            JSONObject j = new JSONObject();
            j.put("s", o.symbol);
            j.put("b", o.base);
            j.put("d", o.side);
            j.put("l", o.leverage);
            j.put("m", o.margin);
            j.put("f", o.fee);
            j.put("p", o.limitPrice);
            j.put("tp", o.tp);
            j.put("sl", o.sl);
            j.put("t", o.time);
            a.put(j);
        }
        return a;
    }

    private JSONObject posJson(Position p, boolean full) throws Exception {
        JSONObject o = new JSONObject();
        o.put("s", p.symbol);
        o.put("b", p.base);
        o.put("d", p.side);
        o.put("l", p.leverage);
        o.put("sz", p.size);
        o.put("e", p.entry);
        o.put("m", p.margin);
        o.put("fo", p.feeOpen);
        o.put("ot", p.openTime);
        o.put("tp", p.tp);
        o.put("sl", p.sl);
        o.put("eff", p.effect);
        o.put("tgt", p.target);
        if (full) {
            o.put("cp", p.closePrice);
            o.put("fc", p.feeClose);
            o.put("pnl", p.pnl);
            o.put("roe", p.roe);
            o.put("ct", p.closeTime);
            o.put("r", p.reason == null ? "" : p.reason);
        }
        return o;
    }

    private void load() {
        try {
            String s = sp.getString("data", null);
            if (s == null) return;
            JSONObject o = new JSONObject(s);
            balance = o.optDouble("balance", START_BALANCE);
            totalRealized = o.optDouble("realized", 0);
            liquidateCount = o.optInt("liq", 0);
            mode = o.optInt("mode", MODE_NORMAL);
            gamblerSeq = o.optInt("gseq", 0);
            JSONArray a = o.optJSONArray("open");
            if (a != null)
                for (int i = 0; i < a.length(); i++) open.add(posFrom(a.getJSONObject(i), false));
            JSONArray h = o.optJSONArray("history");
            if (h != null)
                for (int i = 0; i < h.length(); i++) history.add(posFrom(h.getJSONObject(i), true));
            JSONArray or = o.optJSONArray("orders");
            if (or != null)
                for (int i = 0; i < or.length(); i++) {
                    JSONObject j = or.getJSONObject(i);
                    Order od = new Order();
                    od.symbol = j.getString("s");
                    od.base = j.optString("b", od.symbol.replace("USDT", ""));
                    od.side = j.getInt("d");
                    od.leverage = j.getDouble("l");
                    od.margin = j.getDouble("m");
                    od.fee = j.optDouble("f", 0);
                    od.limitPrice = j.getDouble("p");
                    od.tp = j.optDouble("tp", 0);
                    od.sl = j.optDouble("sl", 0);
                    od.time = j.optLong("t", 0);
                    orders.add(od);
                }
        } catch (Exception ignore) {
        }
    }

    private Position posFrom(JSONObject o, boolean full) throws Exception {
        Position p = new Position();
        p.symbol = o.getString("s");
        p.base = o.optString("b", p.symbol.replace("USDT", ""));
        p.side = o.getInt("d");
        p.leverage = o.getDouble("l");
        p.size = o.getDouble("sz");
        p.entry = o.getDouble("e");
        p.margin = o.getDouble("m");
        p.feeOpen = o.optDouble("fo", 0);
        p.openTime = o.optLong("ot", 0);
        p.tp = o.optDouble("tp", 0);
        p.sl = o.optDouble("sl", 0);
        p.effect = o.optInt("eff", 0);
        p.target = o.optDouble("tgt", 0);
        if (full) {
            p.closed = true;
            p.closePrice = o.optDouble("cp", 0);
            p.feeClose = o.optDouble("fc", 0);
            p.pnl = o.optDouble("pnl", 0);
            p.roe = o.optDouble("roe", 0);
            p.closeTime = o.optLong("ct", 0);
            p.reason = o.optString("r", "");
        }
        return p;
    }
}
