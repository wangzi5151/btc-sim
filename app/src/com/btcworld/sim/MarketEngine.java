package com.btcworld.sim;

import android.os.Handler;
import android.os.Looper;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.Random;
import java.util.zip.GZIPInputStream;

/**
 * 行情引擎：后台线程轮询公开交易所接口（Binance 系 → Gate.io），
 * 全部失败时自动降级为本地随机模拟，保证应用始终可用。
 * 所有对 UI 可见的状态都在主线程上修改。
 */
public class MarketEngine {

    public static final String[] SYMBOLS = {"BTCUSDT", "ETHUSDT", "SOLUSDT", "BNBUSDT", "XRPUSDT", "DOGEUSDT",
            "ADAUSDT", "AVAXUSDT", "LINKUSDT", "LTCUSDT", "DOTUSDT", "NEARUSDT"};
    public static final String[] BASES   = {"BTC", "ETH", "SOL", "BNB", "XRP", "DOGE",
            "ADA", "AVAX", "LINK", "LTC", "DOT", "NEAR"};
    public static final String[] NAMES   = {"比特币", "以太坊", "Solana", "BNB", "瑞波币", "狗狗币",
            "Cardano", "雪崩", "Chainlink", "莱特币", "波卡", "Near"};
    public static final double[] SEED    = {47000, 1450, 155, 315, 0.62, 0.16,
            0.45, 36, 14, 75, 6, 5};
    public static final double[] SIGMA   = {0.0005, 0.0007, 0.0010, 0.0008, 0.0009, 0.0011,
            0.0010, 0.0011, 0.0011, 0.0008, 0.0011, 0.0012};

    public static final String[] TIMEFRAMES = {"1m", "5m", "15m", "1h", "4h", "1d"};

    private static final String[] BINANCE_HOSTS = {
            "https://api.binance.com",
            "https://data-api.binance.vision",
            "https://api.mexc.com"
    };
    private static final String GATE = "https://api.gateio.ws/api/v4";
    private static final int PROVIDERS = BINANCE_HOSTS.length + 1;

    private static final long POLL_MS = 3000;
    private static final int MAX_CANDLES = 200;

    private static MarketEngine instance;

    public static MarketEngine get() {
        if (instance == null) instance = new MarketEngine();
        return instance;
    }

    public enum Mode { LIVE, SIM }

    public volatile Mode mode = Mode.SIM;
    public volatile String source = "本地模拟";

    public final ArrayList<Coin> coins = new ArrayList<>();
    public volatile Coin selected;

    public volatile String timeframe = "1m";
    /** 当前 candles 列表实际对应的周期（拉取成功后更新） */
    private volatile String tfActive = "1m";
    private volatile boolean klineDirty = true;
    private volatile long lastKlineMs = 0;

    public volatile long lastOkMs = 0;

    private final Handler main = new Handler(Looper.getMainLooper());
    private final Random rnd = new Random();
    private Thread worker;
    private volatile boolean stopped = false;
    private int provider = 0;
    private int fails = 0;

    private MarketEngine() {
        for (int i = 0; i < SYMBOLS.length; i++) {
            Coin c = new Coin(SYMBOLS[i], BASES[i], NAMES[i], SEED[i]);
            seed(c, i);
            coins.add(c);
        }
        selected = coins.get(0);
    }

    // ---------------------------------------------------------------- 生命周期

    public void start() {
        if (worker != null) return;
        stopped = false;
        worker = new Thread(new Runnable() {
            @Override
            public void run() { loop(); }
        }, "market-poll");
        worker.setDaemon(true);
        worker.start();
    }

    public void stop() {
        stopped = true;
        Thread w = worker;
        worker = null;
        if (w != null) w.interrupt();
    }

    public void select(Coin c) {
        if (c == null || c == selected) return;
        selected = c;
        klineDirty = true;
        // 未拉取过真实K线的币种：种子K线可能停在旧价位，整体平移到现价避免图表错位
        if (!c.candlesFromFetch && !c.candles.isEmpty()) {
            Candle lastC = c.candles.get(c.candles.size() - 1);
            double d = c.price - lastC.c;
            if (d != 0 && Math.abs(d) < c.price) shiftCandles(c, d);
        }
    }

    public void setTimeframe(String tf) {
        if (tf == null || tf.equals(timeframe)) return;
        timeframe = tf;
        klineDirty = true;
    }

    public Coin bySymbol(String s) {
        for (Coin c : coins) if (c.symbol.equals(s)) return c;
        return null;
    }

    public static long tfMs(String tf) {
        if ("5m".equals(tf)) return 300000L;
        if ("15m".equals(tf)) return 900000L;
        if ("1h".equals(tf)) return 3600000L;
        if ("4h".equals(tf)) return 14400000L;
        if ("1d".equals(tf)) return 86400000L;
        return 60000L;
    }

    // ---------------------------------------------------------------- 轮询线程

    private void loop() {
        while (!stopped) {
            boolean ok = pollOnce();
            if (ok) {
                fails = 0;
                main.post(new Runnable() {
                    @Override
                    public void run() { lastOkMs = System.currentTimeMillis(); }
                });
            } else {
                fails++;
                if (fails == 2) {
                    main.post(new Runnable() {
                        @Override
                        public void run() {
                            if (mode != Mode.SIM) {
                                mode = Mode.SIM;
                                source = "本地模拟";
                            }
                        }
                    });
                }
            }
            try {
                Thread.sleep(POLL_MS);
            } catch (InterruptedException e) {
                break;
            }
        }
    }

    private boolean pollOnce() {
        for (int i = 0; i < PROVIDERS; i++) {
            int idx = (provider + i) % PROVIDERS;
            try {
                boolean ok;
                if (idx < BINANCE_HOSTS.length) ok = fetchBinance(BINANCE_HOSTS[idx]);
                else ok = fetchGate();
                if (ok) {
                    provider = idx;
                    return true;
                }
            } catch (Throwable ignore) {
                // 尝试下一个数据源
            }
        }
        return false;
    }

    // ---------------------------------------------------------------- Binance 系

    private boolean fetchBinance(String host) throws Exception {
        String body = get(host + "/api/v3/ticker/24hr?symbols=" + encSymbols(), 6000);
        JSONArray arr = new JSONArray(body);
        if (arr.length() == 0) return false;

        ArrayList<Object[]> rows = new ArrayList<>();
        for (int i = 0; i < arr.length(); i++) {
            JSONObject o = arr.getJSONObject(i);
            rows.add(new Object[]{
                    o.getString("symbol"),
                    o.getDouble("lastPrice"),
                    o.getDouble("openPrice"),
                    o.getDouble("highPrice"),
                    o.getDouble("lowPrice"),
                    o.getDouble("quoteVolume"),
                    o.getDouble("priceChangePercent")
            });
        }

        final Coin sel = selected;
        double[][] bids = null, asks = null;
        try {
            String d = get(host + "/api/v3/depth?symbol=" + sel.symbol + "&limit=10", 5000);
            JSONObject dj = new JSONObject(d);
            bids = levels(dj.getJSONArray("bids"));
            asks = levels(dj.getJSONArray("asks"));
        } catch (Exception ignore) {
        }

        ArrayList<double[]> tr = null;
        try {
            String t = get(host + "/api/v3/trades?symbol=" + sel.symbol + "&limit=15", 5000);
            JSONArray ta = new JSONArray(t);
            ArrayList<double[]> list = new ArrayList<>();
            for (int i = ta.length() - 1; i >= 0; i--) {   // 转为新→旧
                JSONObject e = ta.getJSONObject(i);
                list.add(new double[]{
                        e.getDouble("price"), e.getDouble("qty"),
                        e.getLong("time"), e.getBoolean("isBuyerMaker") ? 0 : 1});
            }
            tr = list;
        } catch (Exception ignore) {
        }

        ArrayList<Candle> kl = null;
        String tfUsed = null;
        if (klineDirty || System.currentTimeMillis() - lastKlineMs > 30000) {
            try {
                String tf = timeframe;
                String k = get(host + "/api/v3/klines?symbol=" + sel.symbol + "&interval=" + tf + "&limit=150", 6000);
                JSONArray ka = new JSONArray(k);
                ArrayList<Candle> list = new ArrayList<>();
                for (int i = 0; i < ka.length(); i++) {
                    JSONArray e = ka.getJSONArray(i);
                    list.add(new Candle(e.getLong(0), e.getDouble(1), e.getDouble(2),
                            e.getDouble(3), e.getDouble(4), e.getDouble(5)));
                }
                if (!list.isEmpty()) {
                    kl = list;
                    tfUsed = tf;
                }
            } catch (Exception ignore) {
            }
        }

        final ArrayList<Object[]> fRows = rows;
        final double[][] fBids = bids, fAsks = asks;
        final ArrayList<Candle> fKl = kl;
        final ArrayList<double[]> fTr = tr;
        final String fTf = tfUsed;
        final String src = "Binance 实时";
        main.post(new Runnable() {
            @Override
            public void run() { apply(fRows, fBids, fAsks, fKl, fTr, fTf, src); }
        });
        return true;
    }

    // ---------------------------------------------------------------- Gate.io

    private boolean fetchGate() throws Exception {
        String body = get(GATE + "/spot/tickers", 6000);
        JSONArray arr = new JSONArray(body);
        if (arr.length() == 0) return false;

        ArrayList<Object[]> rows = new ArrayList<>();
        for (int i = 0; i < arr.length(); i++) {
            JSONObject o = arr.getJSONObject(i);
            String pair = o.optString("currency_pair");
            if (pair == null || !pair.endsWith("_USDT")) continue;
            String base = pair.substring(0, pair.length() - 5);
            if (bySymbol(base + "USDT") == null) continue;
            double last = o.getDouble("last");
            double pct = o.optDouble("change_percentage", 0);
            double open = last / (1 + pct / 100.0);
            rows.add(new Object[]{
                    base + "USDT",
                    last,
                    open,
                    o.optDouble("high_24h", last),
                    o.optDouble("low_24h", last),
                    o.optDouble("quote_volume", 0),
                    pct
            });
        }
        if (rows.isEmpty()) return false;

        final Coin sel = selected;
        String gPair = sel.base + "_USDT";
        double[][] bids = null, asks = null;
        try {
            String d = get(GATE + "/spot/order_book?currency_pair=" + gPair + "&limit=10", 5000);
            JSONObject dj = new JSONObject(d);
            bids = levels(dj.getJSONArray("bids"));
            asks = levels(dj.getJSONArray("asks"));
        } catch (Exception ignore) {
        }

        ArrayList<double[]> tr = null;
        try {
            String t = get(GATE + "/spot/trades?currency_pair=" + gPair + "&limit=15", 5000);
            JSONArray ta = new JSONArray(t);
            ArrayList<double[]> list = new ArrayList<>();
            for (int i = 0; i < ta.length(); i++) {
                JSONObject e = ta.getJSONObject(i);
                long tm = (long) Double.parseDouble(e.optString("create_time_ms", "0"));
                list.add(new double[]{e.getDouble("price"), e.getDouble("amount"),
                        tm, "buy".equals(e.optString("side")) ? 1 : 0});
            }
            tr = list;
        } catch (Exception ignore) {
        }

        ArrayList<Candle> kl = null;
        String tfUsed = null;
        if (klineDirty || System.currentTimeMillis() - lastKlineMs > 30000) {
            try {
                String tf = timeframe;
                String k = get(GATE + "/spot/candlesticks?currency_pair=" + gPair + "&interval=" + tf + "&limit=150", 6000);
                JSONArray ka = new JSONArray(k);
                ArrayList<Candle> list = new ArrayList<>();
                for (int i = 0; i < ka.length(); i++) {
                    JSONArray e = ka.getJSONArray(i);
                    // [ts(秒), 成交额(quote), close, high, low, open, 成交量(base), 是否收盘]
                    long t = (long) (e.getDouble(0) * 1000);
                    list.add(new Candle(t, e.getDouble(5), e.getDouble(3),
                            e.getDouble(4), e.getDouble(2), e.getDouble(6)));
                }
                if (!list.isEmpty()) {
                    kl = list;
                    tfUsed = tf;
                }
            } catch (Exception ignore) {
            }
        }

        final ArrayList<Object[]> fRows = rows;
        final double[][] fBids = bids, fAsks = asks;
        final ArrayList<Candle> fKl = kl;
        final ArrayList<double[]> fTr = tr;
        final String fTf = tfUsed;
        final String src = "Gate.io 实时";
        main.post(new Runnable() {
            @Override
            public void run() { apply(fRows, fBids, fAsks, fKl, fTr, fTf, src); }
        });
        return true;
    }

    // ---------------------------------------------------------------- 应用到主线程状态

    private void apply(ArrayList<Object[]> rows, double[][] bids, double[][] asks,
                       ArrayList<Candle> kl, ArrayList<double[]> tr, String tfUsed, String src) {
        for (Object[] r : rows) {
            Coin c = bySymbol((String) r[0]);
            if (c == null) continue;
            c.realPrice = (Double) r[1];
            c.targetPrice = c.realPrice + c.modeOffset;   // 目标价；显示价由 smoothTick 平滑跟随
            c.open24 = (Double) r[2];
            c.high24 = (Double) r[3];
            c.low24 = (Double) r[4];
            c.quoteVol = (Double) r[5];
            c.changePct = (Double) r[6];
        }

        Coin sel = selected;
        if (bids != null && bids.length > 0) sel.bids = bids;
        if (asks != null && asks.length > 0) sel.asks = asks;
        if (tr != null && !tr.isEmpty()) {
            sel.trades.clear();
            sel.trades.addAll(tr);
        }

        if (kl != null && tfUsed != null) {
            sel.candles = kl;
            sel.candlesFromFetch = true;
            if (sel.modeOffset != 0) shiftCandles(sel, sel.modeOffset);  // 真实K线并入演算空间
            tfActive = tfUsed;
            lastKlineMs = System.currentTimeMillis();
            if (tfUsed.equals(timeframe)) klineDirty = false;
        }

        mode = Mode.LIVE;
        source = src;
    }

    // ---------------------------------------------------------------- K线维护

    private void tickCandle(Coin c, boolean useTf) {
        ArrayList<Candle> cs = c.candles;
        if (cs.isEmpty()) return;
        long tfms = useTf ? tfMs(tfActive) : 60000L;
        long now = System.currentTimeMillis();
        long bucket = now / tfms * tfms;
        Candle last = cs.get(cs.size() - 1);
        if (last.t < bucket) {
            cs.add(new Candle(bucket, last.c, c.price, c.price, c.price,
                    mode == Mode.SIM ? rnd.nextDouble() * simVol(c) : 0));
            while (cs.size() > MAX_CANDLES) cs.remove(0);
        } else {
            last.c = c.price;
            if (c.price > last.h) last.h = c.price;
            if (c.price < last.l) last.l = c.price;
            if (mode == Mode.SIM) last.v += rnd.nextDouble() * simVol(c) * 0.08;
        }
    }

    private double simVol(Coin c) {
        double p = Math.max(c.price, 1e-9);
        return (c.base.equals("BTC") ? 12 : c.base.equals("DOGE") ? 900000 : 3000) * (0.4 + rnd.nextDouble());
    }

    /** 图表展示用K线（按所选周期聚合） */
    public ArrayList<Candle> chartData() {
        Coin c = selected;
        if (c == null) return new ArrayList<>();
        if (c.candles.isEmpty()) return c.candles;
        if (timeframe.equals(tfActive)) return c.candles;
        if (mode == Mode.LIVE) return c.candles;   // 等待下一次按新周期拉取
        ArrayList<Candle> agg = aggregate(c.candles, tfMs(timeframe));
        return agg.size() >= 2 ? agg : c.candles;  // 聚合结果过少时退回原始数据
    }

    private static ArrayList<Candle> aggregate(ArrayList<Candle> src, long tfms) {
        ArrayList<Candle> out = new ArrayList<>();
        long curB = Long.MIN_VALUE;
        Candle cur = null;
        for (Candle k : src) {
            long b = k.t / tfms * tfms;
            if (cur == null || b != curB) {
                cur = new Candle(b, k.o, k.h, k.l, k.c, k.v);
                out.add(cur);
                curB = b;
            } else {
                if (k.h > cur.h) cur.h = k.h;
                if (k.l < cur.l) cur.l = k.l;
                cur.c = k.c;
                cur.v += k.v;
            }
        }
        return out;
    }

    // ---------------------------------------------------------------- 本地模拟（降级）

    public void simulateTick() {
        if (mode != Mode.LIVE) {
            for (int i = 0; i < coins.size(); i++) {
                Coin c = coins.get(i);
                double s = SIGMA[i];
                double drift = 0.18 * s * Math.sin((System.currentTimeMillis() / 60000.0) + i);
                double real = c.realPrice > 0 ? c.realPrice : c.targetPrice;
                real *= Math.exp(s * rnd.nextGaussian() + drift * 0.02);
                c.realPrice = real;
                c.targetPrice = real + c.modeOffset;   // 目标价；显示价由 smoothTick 平滑跟随
                if (c.price > c.high24) c.high24 = c.price;
                if (c.price < c.low24) c.low24 = c.price;
                if (c.open24 > 0) c.changePct = (c.price / c.open24 - 1) * 100;
            }
        }
        Coin sel = selected;
        if (sel != null) {
            if (mode != Mode.LIVE || sel.bids.length == 0) buildSimBook(sel);
            if (mode != Mode.LIVE || sel.trades.isEmpty()) simTrades(sel);
        }
    }

    /**
     * 每秒驱动：显示价向目标价平滑靠拢（0.35 系数），并更新K线。
     * 这是消除"锯齿跳变/卡顿"的关键——真实行情 3 秒一跳、模式偏移每秒推进，
     * 都不再直接打到显示价上，而是被平滑插值吸收。
     */
    public void smoothTick() {
        for (Coin c : coins) {
            c.price = smoothStep(c.price, c.targetPrice);
            tickCandle(c, mode == Mode.LIVE && c == selected);
        }
    }

    /** 单步平滑（纯函数，便于单测）：向目标靠拢 35%，极小差距时吸附 */
    public static double smoothStep(double price, double target) {
        double gap = target - price;
        double eps = Math.max(1e-9, Math.abs(target) * 2e-5);
        if (Math.abs(gap) <= eps) return target;
        return price + gap * 0.35;
    }

    // ---------------------------------------------------------------- 模式演算（让曲线跟着剧本走）

    /**
     * 按模式持仓推进价格偏移：必赚单助涨、连跪单助跌（方向随多空翻转）；
     * 所有K线整体平移，保证图表、标记价、盈亏始终处于同一价格空间。
     */
    public void applyModeDrift(TradeStore store) {
        for (Coin c : coins) {
            double bias = store.biasFor(c.symbol);
            double real = c.realPrice > 0 ? c.realPrice : c.targetPrice;
            double old = c.modeOffset;
            double next = stepOffset(real, old, bias);
            double d = next - old;
            c.modeOffset = next;
            if (d != 0) {
                c.targetPrice = real + next;    // 只改目标价；显示价由 smoothTick 平滑跟随
                shiftCandles(c, d);
            }
        }
    }

    /** 单步偏移：bias>0 助涨 / <0 助跌 / =0 衰减回真实价；上限 ±2.5% */
    public static double stepOffset(double real, double old, double bias) {
        double cap = real * 0.025;
        if (bias == 0) {
            if (Math.abs(old) < real * 0.0002) return 0;
            return old * 0.72;      // 快速回归真实行情（约 8 秒归零）
        }
        double rate = 0.0007 + 0.0006 * Math.min(1.0, Math.abs(bias));
        double next = old + Math.signum(bias) * real * rate;
        if (next > cap) next = cap;
        if (next < -cap) next = -cap;
        return next;
    }

    private static void shiftCandles(Coin c, double d) {
        for (int i = 0; i < c.candles.size(); i++) {
            Candle k = c.candles.get(i);
            k.o += d;
            k.h += d;
            k.l += d;
            k.c += d;
        }
    }

    /** 模拟成交流（仅在实时成交不可用时兜底） */
    private void simTrades(Coin c) {
        long now = System.currentTimeMillis();
        int add = 1 + rnd.nextInt(3);
        double tick = Math.max(c.price * 0.00002, 1e-7);
        for (int i = 0; i < add; i++) {
            double p = c.price + (rnd.nextDouble() - 0.5) * tick * 4;
            double q = simAmount(c) * (0.01 + rnd.nextDouble() * 0.25);
            c.trades.add(0, new double[]{p, q, now - i * 500L, rnd.nextBoolean() ? 1 : 0});
        }
        while (c.trades.size() > 15) c.trades.remove(c.trades.size() - 1);
    }

    private void buildSimBook(Coin c) {
        double tick = Math.max(c.price * 0.00002, 0.0000001);
        double[][] b = new double[8][2];
        double[][] a = new double[8][2];
        for (int i = 0; i < 8; i++) {
            double off = tick * (i + 1) * (1 + rnd.nextInt(3));
            a[i][0] = c.price + off;
            b[i][0] = c.price - off;
            a[i][1] = simAmount(c);
            b[i][1] = simAmount(c);
        }
        c.bids = b;
        c.asks = a;
    }

    private double simAmount(Coin c) {
        double base;
        if (c.price >= 1000) base = 1.5;
        else if (c.price >= 10) base = 60;
        else if (c.price >= 1) base = 800;
        else base = 200000;
        return base * (0.05 + rnd.nextDouble() * rnd.nextDouble() * 3);
    }

    // ---------------------------------------------------------------- 种子数据

    private void seed(Coin c, int idx) {
        long now = System.currentTimeMillis();
        long bucket = (now / 60000) * 60000;
        int n = 150;
        double s = SIGMA[idx] * 2.6;
        double[] closes = new double[n];
        double q = c.price;
        for (int i = 0; i < n; i++) {
            q *= Math.exp(s * rnd.nextGaussian());
            closes[i] = q;
        }
        double adj = c.price / closes[n - 1];
        ArrayList<Candle> list = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            double close = closes[i] * adj;
            double open = i == 0 ? close * (1 - s) : closes[i - 1] * adj;
            double hi = Math.max(open, close) * (1 + Math.abs(rnd.nextGaussian()) * s * 0.7);
            double lo = Math.min(open, close) * (1 - Math.abs(rnd.nextGaussian()) * s * 0.7);
            long t = bucket - (n - 1 - i) * 60000L;
            list.add(new Candle(t, open, hi, lo, close, simVol(c) * (0.5 + rnd.nextDouble())));
        }
        c.candles = list;
        c.candlesFromFetch = false;
        c.price = list.get(n - 1).c;
        c.targetPrice = c.price;
        c.realPrice = c.price;
        c.open24 = c.price / (1 + (rnd.nextDouble() * 6 - 3) / 100);
        c.changePct = (c.price / c.open24 - 1) * 100;
        c.high24 = Math.max(c.price, c.open24) * 1.012;
        c.low24 = Math.min(c.price, c.open24) * 0.988;
        c.quoteVol = (c.base.equals("BTC") ? 1.2e9 : c.base.equals("DOGE") ? 4e8 : 3e8) * (0.6 + rnd.nextDouble());
        buildSimBook(c);
    }

    // ---------------------------------------------------------------- HTTP

    private static double[][] levels(JSONArray a) throws Exception {
        double[][] out = new double[a.length()][2];
        for (int i = 0; i < a.length(); i++) {
            JSONArray e = a.getJSONArray(i);
            out[i][0] = e.getDouble(0);
            out[i][1] = e.getDouble(1);
        }
        return out;
    }

    private String encSymbols() {
        StringBuilder sb = new StringBuilder("%5B");
        for (int i = 0; i < SYMBOLS.length; i++) {
            if (i > 0) sb.append("%2C");
            sb.append("%22").append(SYMBOLS[i]).append("%22");
        }
        return sb.append("%5D").toString();
    }

    private String get(String url, int timeout) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(timeout);
        c.setReadTimeout(timeout);
        c.setRequestMethod("GET");
        c.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 13) BTC-Sim/1.0");
        c.setRequestProperty("Accept", "application/json");
        c.setRequestProperty("Accept-Encoding", "gzip");
        try {
            int code = c.getResponseCode();
            if (code >= 400) throw new IOException("http " + code);
            InputStream in = c.getInputStream();
            String enc = c.getContentEncoding();
            if (enc != null && enc.contains("gzip")) in = new GZIPInputStream(in);
            BufferedReader br = new BufferedReader(new InputStreamReader(in, "UTF-8"));
            StringBuilder sb = new StringBuilder();
            String line;
            while ((line = br.readLine()) != null) sb.append(line);
            br.close();
            return sb.toString();
        } finally {
            c.disconnect();
        }
    }
}
