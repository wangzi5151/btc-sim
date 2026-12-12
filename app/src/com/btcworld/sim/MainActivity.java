package com.btcworld.sim;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.AlphaAnimation;
import android.view.animation.Animation;
import android.view.animation.AnimationSet;
import android.view.animation.OvershootInterpolator;
import android.view.animation.ScaleAnimation;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Locale;

public class MainActivity extends Activity {

    private static final int UP = 0xFF2EBD85;
    private static final int DOWN = 0xFFF6465D;

    private MarketEngine engine;
    private TradeStore store;
    private final Handler ui = new Handler(Looper.getMainLooper());

    private TextView tvSymbol, tvPrice, tvChange, tvSource, tvHighLow, tvVol;
    private CandlestickChartView chart;
    private OrderBookView book;
    private RecentTradesView tape;
    private LinearLayout chipRow, tfRow;
    private View panelMarket, panelPositions, panelAssets, actionBar;
    private TextView tabMarket, tabPositions, tabAssets;
    private TextView btnLong, btnShort;
    private LinearLayout orderContainer, posContainer;
    private TextView labelOrders, labelPositions, tvEmpty;
    private ListView listHistory;
    private TextView tvNoHistory;
    private TextView tvPosEquity, tvPosBalance, tvPosFloat;
    private TextView tvEquity, tvAssetBalance, tvAssetMargin, tvAssetPnl;
    private TextView tvStatTrades, tvStatWin, tvStatLiq, btnReset;
    private TextView tvModeBadge, tvModeDesc;
    private LinearLayout modeRow;
    private TextView fxOverlay;
    private View fxScrim;

    // 价格跳动闪烁 / 庆祝去重
    private String lastPriceText = "";
    private double lastPriceVal = 0;
    private long celebratedAt = 0;
    private long lastFlashAt = 0;
    private boolean lastFlashDir = true;
    private final Runnable unflashPrice = new Runnable() {
        @Override public void run() {
            if (tvPrice != null) tvPrice.setBackgroundColor(0x00000000);
        }
    };

    private final ArrayList<LinearLayout> chipBoxes = new ArrayList<>();
    private final ArrayList<TextView> chipPrices = new ArrayList<>();
    private final ArrayList<TextView> tfBoxes = new ArrayList<>();
    private final ArrayList<TextView> modeChips = new ArrayList<>();

    private int tab = 0;
    private BaseAdapter histAdapter;
    private ArrayList<Position> records = new ArrayList<>();

    // 列表视图缓存：仅当持仓/委托变化时重建，避免每秒重建导致滚动位置跳动
    private final ArrayList<View> posViews = new ArrayList<>();
    private final ArrayList<Position> posBound = new ArrayList<>();
    private final ArrayList<View> orderViews = new ArrayList<>();
    private final ArrayList<Order> orderBound = new ArrayList<>();

    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            try {
                engine.simulateTick();
                engine.applyModeDrift(store);   // 娱乐模式：让曲线朝剧本方向走
                engine.smoothTick();            // 显示价平滑跟随目标价（消除锯齿跳变）

                for (Order o : store.checkOrders()) {
                    toast("委托成交 " + o.label() + " @ " + Ui.price(o.limitPrice));
                }
                for (Position p : store.checkTpSl()) {
                    toast(p.base + "/USDT " + p.reason + "平仓  盈亏 " + Ui.signed(p.pnl) + " USDT");
                }
                for (Position p : store.checkLiquidation()) {
                    toast(p.base + "/USDT " + (p.side > 0 ? "多" : "空") + "单已强平  亏损 "
                            + Ui.signed(p.pnl) + " USDT");
                }

                refresh();
            } catch (Throwable ignored) {
                // 防御：任何单帧异常都不应让应用崩溃或中断主循环
            }
            ui.postDelayed(this, 1000);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        engine = MarketEngine.get();
        store = TradeStore.get(this);

        tvSymbol = findViewById(R.id.tvSymbol);
        tvPrice = findViewById(R.id.tvPrice);
        tvChange = findViewById(R.id.tvChange);
        tvSource = findViewById(R.id.tvSource);
        tvHighLow = findViewById(R.id.tvHighLow);
        tvVol = findViewById(R.id.tvVol);
        chart = findViewById(R.id.chart);
        book = findViewById(R.id.book);
        tape = findViewById(R.id.tape);
        chipRow = findViewById(R.id.chipRow);
        tfRow = findViewById(R.id.tfRow);
        panelMarket = findViewById(R.id.panelMarket);
        panelPositions = findViewById(R.id.panelPositions);
        panelAssets = findViewById(R.id.panelAssets);
        actionBar = findViewById(R.id.actionBar);
        tabMarket = findViewById(R.id.tabMarket);
        tabPositions = findViewById(R.id.tabPositions);
        tabAssets = findViewById(R.id.tabAssets);
        btnLong = findViewById(R.id.btnLong);
        btnShort = findViewById(R.id.btnShort);
        orderContainer = findViewById(R.id.orderContainer);
        posContainer = findViewById(R.id.posContainer);
        labelOrders = findViewById(R.id.labelOrders);
        labelPositions = findViewById(R.id.labelPositions);
        tvEmpty = findViewById(R.id.tvEmpty);
        listHistory = findViewById(R.id.listHistory);
        tvNoHistory = findViewById(R.id.tvNoHistory);
        tvPosEquity = findViewById(R.id.tvPosEquity);
        tvPosBalance = findViewById(R.id.tvPosBalance);
        tvPosFloat = findViewById(R.id.tvPosFloat);
        tvEquity = findViewById(R.id.tvEquity);
        tvAssetBalance = findViewById(R.id.tvAssetBalance);
        tvAssetMargin = findViewById(R.id.tvAssetMargin);
        tvAssetPnl = findViewById(R.id.tvAssetPnl);
        tvStatTrades = findViewById(R.id.tvStatTrades);
        tvStatWin = findViewById(R.id.tvStatWin);
        tvStatLiq = findViewById(R.id.tvStatLiq);
        btnReset = findViewById(R.id.btnReset);
        tvModeBadge = findViewById(R.id.tvModeBadge);
        modeRow = findViewById(R.id.modeRow);
        tvModeDesc = findViewById(R.id.tvModeDesc);
        fxOverlay = findViewById(R.id.fxOverlay);
        fxScrim = findViewById(R.id.fxScrim);
        celebratedAt = System.currentTimeMillis();   // 只庆祝本次启动后的新平仓

        buildChips();
        buildTimeframes();
        buildModeRow();
        buildHistoryAdapter();

        tabMarket.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { setTab(0); }
        });
        tabPositions.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { setTab(1); }
        });
        tabAssets.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { setTab(2); }
        });
        btnLong.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { showOrder(1); }
        });
        btnShort.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { showOrder(-1); }
        });
        btnReset.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { confirmReset(); }
        });

        setTab(0);
        engine.start();
        ui.postDelayed(tick, 600);
    }

    @Override
    protected void onPause() {
        super.onPause();
        store.save();
    }

    @Override
    protected void onDestroy() {
        ui.removeCallbacksAndMessages(null);   // 清理 tick / 闪烁 / 庆祝等全部延时回调
        store.save();
        engine.stop();
        super.onDestroy();
    }

    // ---------------------------------------------------------------- 顶部

    private void buildChips() {
        for (final Coin c : engine.coins) {
            LinearLayout box = new LinearLayout(this);
            box.setOrientation(LinearLayout.VERTICAL);
            box.setBackgroundResource(R.drawable.tf_bg);
            box.setPadding(dp(10), dp(6), dp(10), dp(6));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.rightMargin = dp(6);
            box.setLayoutParams(lp);

            TextView name = new TextView(this);
            name.setText(c.base);
            name.setTextColor(0xFFEAECEF);
            name.setTextSize(12);
            name.setTypeface(null, android.graphics.Typeface.BOLD);
            box.addView(name);

            TextView price = new TextView(this);
            price.setText("--");
            price.setTextColor(0xFF8A94A6);
            price.setTextSize(10);
            price.setPadding(0, dp(2), 0, 0);
            box.addView(price);

            box.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    engine.select(c);
                    for (int i = 0; i < engine.coins.size(); i++)
                        chipBoxes.get(i).setSelected(engine.coins.get(i) == c);
                    chart.resetView();          // 切换币种：回到最新K线
                    refresh();
                }
            });

            chipRow.addView(box);
            chipBoxes.add(box);
            chipPrices.add(price);
        }
        if (!chipBoxes.isEmpty()) chipBoxes.get(0).setSelected(true);
    }

    private void buildTimeframes() {
        for (final String tf : MarketEngine.TIMEFRAMES) {
            TextView t = new TextView(this);
            t.setText(tf);
            t.setTextColor(0xFF8A94A6);
            t.setTextSize(12);
            t.setGravity(android.view.Gravity.CENTER);
            t.setBackgroundResource(R.drawable.tf_bg);
            t.setPadding(dp(12), dp(5), dp(12), dp(5));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            lp.rightMargin = dp(4);
            t.setLayoutParams(lp);
            t.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    engine.setTimeframe(tf);
                    for (int i = 0; i < tfBoxes.size(); i++) {
                        TextView o = tfBoxes.get(i);
                        boolean sel = o.getText().toString().equals(tf);
                        o.setSelected(sel);
                        o.setTextColor(sel ? 0xFF0B0E11 : 0xFF8A94A6);
                    }
                    chart.resetView();          // 切换周期：回到最新K线
                    refresh();
                }
            });
            tfRow.addView(t);
            tfBoxes.add(t);
        }
        if (!tfBoxes.isEmpty()) {
            tfBoxes.get(0).setSelected(true);
            tfBoxes.get(0).setTextColor(0xFF0B0E11);
        }
    }

    // ---------------------------------------------------------------- 游戏模式

    private void buildModeRow() {
        final int[] modes = {TradeStore.MODE_NORMAL, TradeStore.MODE_BUFFETT, TradeStore.MODE_GAMBLER};
        final String[] names = {"普通", "巴菲特", "赌神"};
        for (int i = 0; i < names.length; i++) {
            final int m = modes[i];
            TextView t = new TextView(this);
            t.setText(names[i]);
            t.setGravity(android.view.Gravity.CENTER);
            t.setTextSize(13);
            t.setBackgroundResource(R.drawable.tf_bg);
            t.setPadding(dp(6), dp(8), dp(6), dp(8));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            lp.rightMargin = dp(6);
            t.setLayoutParams(lp);
            t.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    int prev = store.mode;
                    store.mode = m;
                    store.applyModeToOpen();     // 立即作用于已持仓：退出模式 = 演算清零
                    store.save();
                    syncModeUi();
                    toast("已切换：" + modeName(m)
                            + (m == TradeStore.MODE_NORMAL && prev != TradeStore.MODE_NORMAL
                            ? " · 全部持仓演算已关闭" : ""));
                }
            });
            modeRow.addView(t);
            modeChips.add(t);
        }
        syncModeUi();
    }

    private void syncModeUi() {
        for (int i = 0; i < modeChips.size(); i++) {
            boolean sel = i == store.mode;
            TextView t = modeChips.get(i);
            t.setSelected(sel);
            t.setTextColor(sel ? 0xFF0B0E11 : 0xFF8A94A6);
        }
        tvModeDesc.setText(modeDesc(store.mode));
        updateModeBadge();
    }

    private String modeName(int m) {
        return m == TradeStore.MODE_BUFFETT ? "巴菲特模式"
                : m == TradeStore.MODE_GAMBLER ? "赌神模式" : "普通模式";
    }

    private String modeDesc(int m) {
        if (m == TradeStore.MODE_BUFFETT)
            return "只要开仓就必赚：浮盈有保底、平仓至少 +3% 收益、永远不会被强平。";
        if (m == TradeStore.MODE_GAMBLER)
            return "按开仓顺序 5 笔一循环：前 4 笔必亏（-10%~-30% 保证金），第 5 笔必大赚（+120%~+300%）。";
        return "真实规则：完全按行情盈亏，可能亏损，也可能被强平。";
    }

    private void updateModeBadge() {
        if (store.mode == TradeStore.MODE_NORMAL) {
            tvModeBadge.clearAnimation();
            tvModeBadge.setVisibility(View.GONE);
        } else if (store.mode == TradeStore.MODE_BUFFETT) {
            tvModeBadge.setVisibility(View.VISIBLE);
            tvModeBadge.setText("巴菲特模式");
            tvModeBadge.setBackgroundResource(R.drawable.pill_orange);
            tvModeBadge.setTextColor(0xFFF7931A);
            pulseBadge();
        } else {
            tvModeBadge.setVisibility(View.VISIBLE);
            tvModeBadge.setText("赌神模式");
            tvModeBadge.setBackgroundResource(R.drawable.pill_purple);
            tvModeBadge.setTextColor(0xFFA78BFA);
            pulseBadge();
        }
    }

    /** 模式角标呼吸闪烁 */
    private void pulseBadge() {
        if (tvModeBadge.getAnimation() != null) return;
        AlphaAnimation a = new AlphaAnimation(0.3f, 1f);
        a.setDuration(850);
        a.setRepeatCount(Animation.INFINITE);
        a.setRepeatMode(Animation.REVERSE);
        tvModeBadge.startAnimation(a);
    }

    // ---------------------------------------------------------------- 庆祝浮层

    /** 收益率 ≥100% 的平仓触发全屏庆祝动效（去重按平仓时间） */
    private void checkCelebration() {
        if (store.history.isEmpty()) return;
        Position last = store.history.get(0);
        if (last.closeTime <= celebratedAt) return;
        celebratedAt = last.closeTime;
        if (last.closed && last.pnl > 0 && last.roe >= 100) {
            celebrate("大赚！\n" + Ui.signed(last.pnl) + " USDT\n+" + (int) last.roe + "%");
        }
    }

    private void celebrate(String text) {
        fxOverlay.setText(text);
        fxOverlay.setVisibility(View.VISIBLE);
        fxScrim.setVisibility(View.VISIBLE);

        AnimationSet in = new AnimationSet(true);
        ScaleAnimation sc = new ScaleAnimation(0.5f, 1.08f, 0.5f, 1.08f,
                Animation.RELATIVE_TO_SELF, 0.5f,
                Animation.RELATIVE_TO_SELF, 0.5f);
        sc.setDuration(360);
        AlphaAnimation al = new AlphaAnimation(0f, 1f);
        al.setDuration(300);
        in.addAnimation(sc);
        in.addAnimation(al);
        in.setInterpolator(new OvershootInterpolator(1.4f));
        fxOverlay.startAnimation(in);

        AlphaAnimation scrimIn = new AlphaAnimation(0f, 1f);
        scrimIn.setDuration(280);
        fxScrim.startAnimation(scrimIn);

        ui.postDelayed(new Runnable() {
            @Override public void run() {
                AlphaAnimation out1 = new AlphaAnimation(1f, 0f);
                out1.setDuration(340);
                AlphaAnimation out2 = new AlphaAnimation(1f, 0f);
                out2.setDuration(340);
                fxOverlay.startAnimation(out1);
                fxScrim.startAnimation(out2);
                ui.postDelayed(new Runnable() {
                    @Override public void run() {
                        fxOverlay.setVisibility(View.GONE);
                        fxScrim.setVisibility(View.GONE);
                    }
                }, 350);
            }
        }, 1600);
    }

    // ---------------------------------------------------------------- 页面切换

    private void setTab(int t) {
        tab = t;
        panelMarket.setVisibility(t == 0 ? View.VISIBLE : View.GONE);
        panelPositions.setVisibility(t == 1 ? View.VISIBLE : View.GONE);
        panelAssets.setVisibility(t == 2 ? View.VISIBLE : View.GONE);
        actionBar.setVisibility(t == 0 ? View.VISIBLE : View.GONE);
        tabMarket.setTextColor(t == 0 ? 0xFFF7931A : 0xFF8A94A6);
        tabPositions.setTextColor(t == 1 ? 0xFFF7931A : 0xFF8A94A6);
        tabAssets.setTextColor(t == 2 ? 0xFFF7931A : 0xFF8A94A6);
        tabMarket.setTypeface(null, t == 0 ? android.graphics.Typeface.BOLD : android.graphics.Typeface.NORMAL);
        tabPositions.setTypeface(null, t == 1 ? android.graphics.Typeface.BOLD : android.graphics.Typeface.NORMAL);
        tabAssets.setTypeface(null, t == 2 ? android.graphics.Typeface.BOLD : android.graphics.Typeface.NORMAL);
        refresh();
    }

    // ---------------------------------------------------------------- 刷新

    private void refresh() {
        Coin c = engine.selected;
        if (c == null) return;

        tvSymbol.setText(c.pair);
        String ps = Ui.price(c.price);
        tvPrice.setText(ps);
        // 价格跳动闪烁（绿涨红跌）：带冷却与幅度阈值，平滑走价时不至于每秒都闪
        if (!lastPriceText.isEmpty() && !ps.equals(lastPriceText)) {
            boolean dirUp = c.price > lastPriceVal;
            double move = lastPriceVal > 0 ? Math.abs(c.price / lastPriceVal - 1) : 0;
            long now = System.currentTimeMillis();
            if (now - lastFlashAt > 1800 && (move >= 0.0002 || dirUp != lastFlashDir)) {
                tvPrice.setBackgroundColor(dirUp ? 0x332EBD85 : 0x33F6465D);
                ui.removeCallbacks(unflashPrice);
                ui.postDelayed(unflashPrice, 380);
                lastFlashAt = now;
                lastFlashDir = dirUp;
            }
        }
        lastPriceText = ps;
        lastPriceVal = c.price;
        boolean rise = c.changePct >= 0;
        tvPrice.setTextColor(rise ? UP : DOWN);
        tvChange.setText(Ui.pct(c.changePct));
        tvChange.setBackgroundResource(rise ? R.drawable.pill_green : R.drawable.pill_red);
        tvChange.setTextColor(rise ? UP : DOWN);
        boolean biased = Math.abs(c.modeOffset) > c.realPrice * 0.00005 && c.realPrice > 0;
        tvSource.setText((engine.mode == MarketEngine.Mode.LIVE ? "● " + engine.source : "○ 本地模拟数据")
                + (biased ? " · 模式演算" : ""));
        tvSource.setTextColor(engine.mode == MarketEngine.Mode.LIVE ? UP : 0xFF8A94A6);
        // 显示层钳制：模式演算期间现价可能短暂越出真实 24h 高/低
        tvHighLow.setText("24h高 " + Ui.price(Math.max(c.high24, c.price))
                + "　24h低 " + Ui.price(Math.min(c.low24, c.price)));
        tvVol.setText("24h额 " + Ui.compact(c.quoteVol) + " USDT");

        for (int i = 0; i < engine.coins.size(); i++) {
            Coin cc = engine.coins.get(i);
            TextView p = chipPrices.get(i);
            p.setText(Ui.price(cc.price));
            p.setTextColor(cc.changePct >= 0 ? UP : DOWN);
        }

        chart.setData(engine.chartData());
        book.invalidate();
        tape.invalidate();

        int pend = store.pendingCount();
        tabPositions.setText(pend > 0 ? "持仓 (" + pend + ")" : "持仓");
        updateModeBadge();
        checkCelebration();

        if (tab == 1) {
            tvPosEquity.setText(Ui.usdt(store.equity()));
            tvPosBalance.setText(Ui.usdt(store.balance));
            double fl = store.floatPnl();
            tvPosFloat.setText(Ui.signed(fl));
            tvPosFloat.setTextColor(fl >= 0 ? UP : DOWN);
            renderOrders();
            renderPositions();
        } else if (tab == 2) {
            tvEquity.setText(Ui.usdt(store.equity()));
            tvAssetBalance.setText(Ui.usdt(store.balance));
            tvAssetMargin.setText(Ui.usdt(store.marginUsed()));
            double rl = store.totalRealized;
            tvAssetPnl.setText(Ui.signed(rl));
            tvAssetPnl.setTextColor(rl >= 0 ? UP : DOWN);

            double[] st = store.stats();
            tvStatTrades.setText((int) st[0] + " 笔");
            tvStatWin.setText(st[0] > 0 ? String.format(Locale.US, "%.0f%%", st[1]) : "--");
            tvStatLiq.setText(store.liquidateCount + " 次");

            records = buildRecords();
            histAdapter.notifyDataSetChanged();
            tvNoHistory.setVisibility(records.isEmpty() ? View.VISIBLE : View.GONE);
        }
    }

    private ArrayList<Position> buildRecords() {
        ArrayList<Position> all = new ArrayList<>(store.open);
        all.addAll(store.history);
        Collections.sort(all, new Comparator<Position>() {
            @Override public int compare(Position a, Position b) {
                long ta = a.closed ? a.closeTime : a.openTime;
                long tb = b.closed ? b.closeTime : b.openTime;
                return Long.compare(tb, ta);
            }
        });
        return all;
    }

    // ---------------------------------------------------------------- 委托 / 持仓列表

    private void renderOrders() {
        if (!sameOrders()) {
            orderContainer.removeAllViews();
            orderViews.clear();
            orderBound.clear();
            for (final Order o : store.orders) {
                View v = getLayoutInflater().inflate(R.layout.item_order, orderContainer, false);
                bindOrder(v, o);
                orderContainer.addView(v, cardParams());
                orderViews.add(v);
                orderBound.add(o);
            }
        }
        labelOrders.setVisibility(store.orders.isEmpty() ? View.GONE : View.VISIBLE);
    }

    private boolean sameOrders() {
        if (orderBound.size() != store.orders.size()) return false;
        for (int i = 0; i < orderBound.size(); i++)
            if (orderBound.get(i) != store.orders.get(i)) return false;
        return true;
    }

    private void bindOrder(View v, final Order o) {
        ((TextView) v.findViewById(R.id.tvOrderSide)).setText(o.side > 0 ? "买入开多" : "卖出开空");
        ((TextView) v.findViewById(R.id.tvOrderLabel)).setText(o.base + "/USDT " + (int) o.leverage + "x");
        ((TextView) v.findViewById(R.id.tvOrderDetail)).setText(
                "委托价 " + Ui.price(o.limitPrice) + " · 保证金 " + Ui.usdt(o.margin)
                        + " · 数量 " + Ui.qty(o.qty()) + " " + o.base);
        ((TextView) v.findViewById(R.id.tvOrderSub)).setText(
                "止盈 " + (o.tp > 0 ? Ui.price(o.tp) : "--")
                        + " · 止损 " + (o.sl > 0 ? Ui.price(o.sl) : "--")
                        + " · " + Ui.timeFull(o.time));

        v.findViewById(R.id.btnCancel).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v2) {
                store.cancel(o);
                toast("已撤单，冻结资金已返还");
                refresh();
            }
        });
    }

    private void renderPositions() {
        if (!samePositions()) {
            posContainer.removeAllViews();
            posViews.clear();
            posBound.clear();
            for (final Position p : store.open) {
                View v = getLayoutInflater().inflate(R.layout.item_position, posContainer, false);
                bindPosition(v, p, true);
                posContainer.addView(v, cardParams());
                posViews.add(v);
                posBound.add(p);
            }
        } else {
            // 持仓没变：只刷新数字，不重建视图（滚动位置保持不动）
            for (int i = 0; i < posViews.size(); i++) bindPosition(posViews.get(i), posBound.get(i), false);
        }
        labelPositions.setVisibility(store.open.isEmpty() ? View.GONE : View.VISIBLE);
        boolean nothing = store.open.isEmpty() && store.orders.isEmpty();
        tvEmpty.setVisibility(nothing ? View.VISIBLE : View.GONE);
        tvEmpty.setText(!nothing && store.open.isEmpty()
                ? "暂无持仓，委托成交后将自动开仓" : getString(R.string.no_position));
    }

    private boolean samePositions() {
        if (posBound.size() != store.open.size()) return false;
        for (int i = 0; i < posBound.size(); i++)
            if (posBound.get(i) != store.open.get(i)) return false;
        return true;
    }

    /** full=true 绑定静态内容与点击事件；否则每秒只刷新动态数字 */
    private void bindPosition(View v, final Position p, boolean full) {
        Coin c = engine.bySymbol(p.symbol);
        double mark = c != null ? c.price : p.entry;
        double pnl = p.netPnl(mark);                 // 与结算同一公式：显示即结算
        double roe = p.margin > 0 ? pnl / p.margin * 100 : 0;

        if (full) {
            TextView side = v.findViewById(R.id.tvSide);
            side.setText(p.side > 0 ? "多" : "空");
            side.setBackgroundResource(p.side > 0 ? R.drawable.pill_green : R.drawable.pill_red);
            side.setTextColor(p.side > 0 ? UP : DOWN);
            ((TextView) v.findViewById(R.id.tvPosSymbol)).setText(p.base + "/USDT");
            ((TextView) v.findViewById(R.id.tvLeverage)).setText((int) p.leverage + "x");

            v.findViewById(R.id.btnTpSl).setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v2) { showTpSlDialog(p); }
            });
            v.findViewById(R.id.btnClose).setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v2) {
                    Coin cc = engine.bySymbol(p.symbol);
                    double px = cc != null ? cc.price : p.entry;
                    double net = store.close(p, px, "手动平仓");
                    toast("已平仓 " + p.base + "/USDT  盈亏 " + Ui.signed(net) + " USDT");
                    refresh();
                }
            });
        }

        TextView pnlView = v.findViewById(R.id.tvPnl);
        pnlView.setText(Ui.signed(pnl));
        pnlView.setTextColor(pnl >= 0 ? UP : DOWN);

        TextView roeView = v.findViewById(R.id.tvRoe);
        roeView.setText(Ui.pct(roe));
        roeView.setTextColor(roe >= 0 ? UP : DOWN);

        ((TextView) v.findViewById(R.id.tvEntryRow)).setText(
                "开仓 " + Ui.price(p.entry) + " · 标记 " + Ui.price(mark)
                        + " · 数量 " + Ui.qty(p.size) + " " + p.base
                        + " · 保证金 " + Ui.usdt(p.margin));

        ((TextView) v.findViewById(R.id.tvLiqRow)).setText(
                p.effectTag() + "强平 " + Ui.price(p.liqPrice())
                        + (p.tp > 0 ? " · 止盈 " + Ui.price(p.tp) : "")
                        + (p.sl > 0 ? " · 止损 " + Ui.price(p.sl) : ""));
    }

    private LinearLayout.LayoutParams cardParams() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(8);
        return lp;
    }

    private void buildHistoryAdapter() {
        histAdapter = new BaseAdapter() {
            @Override public int getCount() { return records.size(); }
            @Override public Object getItem(int position) { return records.get(position); }
            @Override public long getItemId(int position) { return position; }

            @Override
            public View getView(int position, View convertView, ViewGroup parent) {
                View v = convertView != null ? convertView
                        : getLayoutInflater().inflate(R.layout.item_trade, parent, false);
                Position p = records.get(position);
                boolean isOpen = !p.closed;

                ((TextView) v.findViewById(R.id.tvTime)).setText(
                        Ui.timeFull(isOpen ? p.openTime : p.closeTime));

                String state = isOpen ? " · 持仓中"
                        : ("强平".equals(p.reason) ? " · 强平"
                        : ("止盈".equals(p.reason) || "止损".equals(p.reason) ? " · " + p.reason : " · 平仓"));
                ((TextView) v.findViewById(R.id.tvAction)).setText(p.openLabel() + state);

                String detail;
                if (isOpen) {
                    Coin c = engine.bySymbol(p.symbol);
                    double mark = c != null ? c.price : p.entry;
                    double pnl = p.netPnl(mark);    // 与结算同一公式：显示即结算
                    detail = "开仓 " + Ui.price(p.entry) + " · 浮动 " + Ui.signed(pnl);
                    TextView res = v.findViewById(R.id.tvResult);
                    res.setText(Ui.signed(pnl));
                    res.setTextColor(pnl >= 0 ? UP : DOWN);
                } else {
                    detail = "开 " + Ui.price(p.entry) + " → 平 " + Ui.price(p.closePrice);
                    TextView res = v.findViewById(R.id.tvResult);
                    res.setText(Ui.signed(p.pnl) + " (" + Ui.pct(p.roe) + ")");
                    res.setTextColor(p.pnl >= 0 ? UP : DOWN);
                }
                ((TextView) v.findViewById(R.id.tvDetail)).setText(detail);
                return v;
            }
        };
        listHistory.setAdapter(histAdapter);
        records = buildRecords();
    }

    // ---------------------------------------------------------------- 止盈止损设置

    private void showTpSlDialog(final Position p) {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(20), dp(6), dp(20), dp(8));

        TextView hint = new TextView(this);
        hint.setTextColor(0xFF8A94A6);
        hint.setTextSize(12);
        hint.setText(p.base + "/USDT " + (p.side > 0 ? "多" : "空") + "单 · 开仓价 " + Ui.price(p.entry)
                + "\n留空表示不设置，触发后按最新价自动平仓");
        root.addView(hint);

        final EditText tpInput = makePriceInput("留空不设置");
        tpInput.setText(p.tp > 0 ? trimNum(p.tp) : "");
        root.addView(label("止盈价（选填）"), cardParamsTop());
        root.addView(tpInput);

        final EditText slInput = makePriceInput("留空不设置");
        slInput.setText(p.sl > 0 ? trimNum(p.sl) : "");
        root.addView(label("止损价（选填）"), cardParamsTop());
        root.addView(slInput);

        final AlertDialog dlg = new AlertDialog.Builder(this, R.style.DarkDialog)
                .setTitle("止盈止损 · " + p.base + "/USDT")
                .setView(wrapDialog(root))
                .setPositiveButton("保存", null)
                .setNegativeButton("取消", null)
                .setNeutralButton("清除设置", null)
                .create();

        dlg.setOnShowListener(new DialogInterface.OnShowListener() {
            @Override public void onShow(DialogInterface d) {
                dlg.getButton(AlertDialog.BUTTON_POSITIVE).setTextColor(0xFFF7931A);
                dlg.getButton(AlertDialog.BUTTON_NEUTRAL).setTextColor(DOWN);
                dlg.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        double tp = parsePrice(tpInput);
                        double sl = parsePrice(slInput);
                        if (Double.isNaN(tp) || Double.isNaN(sl)) {
                            toast("价格格式错误");
                            return;
                        }
                        String err = validateTpSl(p.side, p.entry, tp, sl);
                        if (err != null) {
                            toast(err);
                            return;
                        }
                        store.setTpSl(p, tp, sl);
                        toast("已设置止盈止损");
                        dlg.dismiss();
                        refresh();
                    }
                });
                dlg.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        store.setTpSl(p, 0, 0);
                        toast("已清除止盈止损");
                        dlg.dismiss();
                        refresh();
                    }
                });
            }
        });
        dlg.show();
    }

    private String validateTpSl(int side, double entry, double tp, double sl) {
        if (tp > 0 && sl > 0 && Math.abs(tp - sl) < 1e-12) return "止盈与止损价格不能相同";
        if (side > 0) {
            if (tp > 0 && tp <= entry) return "多单止盈价需高于开仓价";
            if (sl > 0 && sl >= entry) return "多单止损价需低于开仓价";
        } else {
            if (tp > 0 && tp >= entry) return "空单止盈价需低于开仓价";
            if (sl > 0 && sl <= entry) return "空单止损价需高于开仓价";
        }
        return null;
    }

    // ---------------------------------------------------------------- 下单弹窗

    private void showOrder(final int side) {
        final Coin c = engine.selected;
        if (c == null) return;

        final int[] orderType = {0};              // 0 = 市价, 1 = 限价
        final double[] lev = {5};
        final double[] levVals = {1, 3, 5, 10, 20};

        final EditText input = makePriceInput("最低 " + (int) TradeStore.MIN_MARGIN + " USDT");
        input.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        final EditText priceInput = makePriceInput("委托价格");
        priceInput.setText(trimNum(c.price));
        final EditText tpInput = makePriceInput("选填，留空不设置");
        final EditText slInput = makePriceInput("选填，留空不设置");

        final TextView est = new TextView(this);
        est.setTextColor(0xFFEAECEF);
        est.setTextSize(12);
        est.setPadding(0, dp(12), 0, 0);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(20), dp(4), dp(20), dp(8));

        // 类型
        root.addView(label("类型"));
        LinearLayout typeRow = new LinearLayout(this);
        typeRow.setOrientation(LinearLayout.HORIZONTAL);
        final TextView typeMarket = smallChip("市价开仓");
        final TextView typeLimit = smallChip("限价委托");
        typeMarket.setSelected(true);
        typeMarket.setTextColor(0xFF0B0E11);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        tlp.rightMargin = dp(6);
        typeMarket.setLayoutParams(tlp);
        typeLimit.setLayoutParams(tlp2(tlp));
        typeRow.addView(typeMarket);
        typeRow.addView(typeLimit);
        root.addView(typeRow);

        final LinearLayout priceBlock = new LinearLayout(this);
        priceBlock.setOrientation(LinearLayout.VERTICAL);
        priceBlock.setVisibility(View.GONE);
        priceBlock.addView(label("委托价格（USDT）"));
        priceBlock.addView(priceInput);
        root.addView(priceBlock);

        // 杠杆
        root.addView(label("杠杆"));
        LinearLayout levRow = new LinearLayout(this);
        levRow.setOrientation(LinearLayout.HORIZONTAL);
        final ArrayList<TextView> levBtns = new ArrayList<>();
        for (int i = 0; i < levVals.length; i++) {
            final double lv = levVals[i];
            TextView t = smallChip((int) lv + "x");
            boolean isSel = (lv == 5);
            t.setSelected(isSel);
            t.setTextColor(isSel ? 0xFF0B0E11 : 0xFF8A94A6);
            LinearLayout.LayoutParams llp = tlp2(tlp);
            t.setLayoutParams(llp);
            final TextView chip = t;
            t.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    lev[0] = lv;
                    for (TextView o : levBtns) {
                        boolean sel = o == chip;
                        o.setSelected(sel);
                        o.setTextColor(sel ? 0xFF0B0E11 : 0xFF8A94A6);
                    }
                    refreshEstimate(est, c, input, priceInput, lev[0], orderType[0]);
                }
            });
            levBtns.add(t);
            levRow.addView(t);
        }
        root.addView(levRow);

        // 保证金
        root.addView(label("保证金（USDT）"));
        root.addView(input);

        LinearLayout presetRow = new LinearLayout(this);
        presetRow.setOrientation(LinearLayout.HORIZONTAL);
        presetRow.setPadding(0, dp(8), 0, 0);
        final String[] presets = {"100", "500", "1000", "全部"};
        for (final String ps : presets) {
            TextView t = new TextView(this);
            t.setText(ps);
            t.setGravity(android.view.Gravity.CENTER);
            t.setTextSize(12);
            t.setTextColor(0xFFF7931A);
            t.setBackgroundResource(R.drawable.chip_bg);
            t.setPadding(dp(12), dp(6), dp(12), dp(6));
            LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            plp.rightMargin = dp(8);
            t.setLayoutParams(plp);
            t.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    if ("全部".equals(ps)) {
                        input.setText(String.format(Locale.US, "%.2f",
                                Math.max(0, store.balance / (1 + lev[0] * TradeStore.FEE_RATE))));
                    } else input.setText(ps);
                }
            });
            presetRow.addView(t);
        }
        root.addView(presetRow);

        // 止盈 / 止损
        root.addView(label("止盈价（选填）"));
        root.addView(tpInput);
        root.addView(label("止损价（选填）"));
        root.addView(slInput);

        if (store.mode != TradeStore.MODE_NORMAL) {
            TextView modeTip = new TextView(this);
            modeTip.setTextSize(11);
            modeTip.setPadding(0, dp(10), 0, 0);
            modeTip.setTextColor(store.mode == TradeStore.MODE_BUFFETT ? 0xFFF7931A : 0xFFA78BFA);
            modeTip.setText("当前模式：" + modeName(store.mode) + " —— "
                    + (store.mode == TradeStore.MODE_BUFFETT
                    ? "本单开仓即受保护，永不亏损"
                    : "5 笔一循环：前 4 笔必亏，第 5 笔必大赚"));
            root.addView(modeTip);
        }

        TextView info = new TextView(this);
        info.setTextColor(0xFF8A94A6);
        info.setTextSize(12);
        info.setPadding(0, dp(12), 0, 0);
        info.setText("可用余额 " + Ui.usdt(store.balance) + " USDT");
        root.addView(info);

        TextView fee = new TextView(this);
        fee.setTextColor(0xFF5A6474);
        fee.setTextSize(11);
        fee.setPadding(0, dp(5), 0, 0);
        fee.setText("手续费 0.05% · 价格偏离约 " + String.format(Locale.US, "%.2f", 95.0 / lev[0])
                + "% 将触发强平");
        root.addView(fee);

        TextWatcher refreshEst = new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void afterTextChanged(Editable s) {
                refreshEstimate(est, c, input, priceInput, lev[0], orderType[0]);
            }
        };
        input.addTextChangedListener(refreshEst);
        priceInput.addTextChangedListener(refreshEst);
        refreshEstimate(est, c, input, priceInput, lev[0], orderType[0]);

        final AlertDialog dlg = new AlertDialog.Builder(this, R.style.DarkDialog)
                .setTitle((side > 0 ? "买入 / 做多 · " : "卖出 / 做空 · ") + c.pair)
                .setView(wrapDialog(root))
                .setPositiveButton("确认开仓", null)
                .setNegativeButton("取消", null)
                .create();

        dlg.setOnShowListener(new DialogInterface.OnShowListener() {
            @Override public void onShow(DialogInterface d) {
                dlg.getButton(AlertDialog.BUTTON_POSITIVE).setTextColor(side > 0 ? UP : DOWN);
                dlg.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        submitOrder(side, c, orderType[0], lev[0], input, priceInput, tpInput, slInput, dlg);
                    }
                });
            }
        });
        dlg.show();

        // 类型切换（需要在对话框显示后才能改按钮文案）
        View.OnClickListener typeClick = new View.OnClickListener() {
            @Override public void onClick(View v) {
                orderType[0] = (v == typeLimit) ? 1 : 0;
                typeMarket.setSelected(orderType[0] == 0);
                typeLimit.setSelected(orderType[0] == 1);
                typeMarket.setTextColor(orderType[0] == 0 ? 0xFF0B0E11 : 0xFF8A94A6);
                typeLimit.setTextColor(orderType[0] == 1 ? 0xFF0B0E11 : 0xFF8A94A6);
                priceBlock.setVisibility(orderType[0] == 1 ? View.VISIBLE : View.GONE);
                dlg.getButton(AlertDialog.BUTTON_POSITIVE)
                        .setText(orderType[0] == 1 ? "确认委托" : "确认开仓");
                refreshEstimate(est, c, input, priceInput, lev[0], orderType[0]);
            }
        };
        typeMarket.setOnClickListener(typeClick);
        typeLimit.setOnClickListener(typeClick);
    }

    private void submitOrder(int side, Coin c, int type, double leverage,
                             EditText marginInput, EditText priceInput,
                             EditText tpInput, EditText slInput, AlertDialog dlg) {
        double margin;
        try {
            margin = Double.parseDouble(marginInput.getText().toString().trim());
        } catch (Exception e) {
            toast("请输入保证金金额");
            return;
        }
        double tp = parsePrice(tpInput);
        double sl = parsePrice(slInput);
        if (Double.isNaN(tp) || Double.isNaN(sl)) {
            toast("止盈/止损价格格式错误");
            return;
        }

        if (type == 1) {
            double limit;
            try {
                limit = Double.parseDouble(priceInput.getText().toString().trim());
            } catch (Exception e) {
                toast("请输入委托价格");
                return;
            }
            if (limit <= 0) {
                toast("委托价格无效");
                return;
            }
            String errTpSl = validateTpSl(side, limit, tp, sl);
            if (errTpSl != null) {
                toast(errTpSl);
                return;
            }
            String err = store.placeOrder(c, side, leverage, margin, limit, tp, sl);
            if (err != null) {
                toast(err);
                return;
            }
            toast("委托已提交 " + c.pair + " @ " + Ui.price(limit));
            dlg.dismiss();
            setTab(1);
        } else {
            String errTpSl = validateTpSl(side, c.price, tp, sl);
            if (errTpSl != null) {
                toast(errTpSl);
                return;
            }
            String err = store.open(c, side, leverage, margin, c.price, tp, sl);
            if (err != null) {
                toast(err);
                return;
            }
            toast((side > 0 ? "已开多 " : "已开空 ") + c.pair + "  " + Ui.usdt(margin)
                    + " USDT @ " + Ui.price(c.price));
            dlg.dismiss();
            refresh();
        }
    }

    private void refreshEstimate(TextView est, Coin c, EditText marginInput,
                                 EditText priceInput, double lev, int type) {
        double margin = 0;
        try {
            margin = Double.parseDouble(marginInput.getText().toString().trim());
        } catch (Exception ignore) {
        }
        double ref = c.price;
        if (type == 1) {
            try {
                double p = Double.parseDouble(priceInput.getText().toString().trim());
                if (p > 0) ref = p;
            } catch (Exception ignore) {
            }
        }
        if (margin <= 0 || ref <= 0) {
            est.setText("预估可开 --");
            est.setTextColor(0xFF5A6474);
            return;
        }
        double notional = margin * lev;
        double qty = notional / ref;
        boolean ok = margin + notional * TradeStore.FEE_RATE <= store.balance;
        est.setText("预估可开 " + Ui.qty(qty) + " " + c.base + "（名义 " + Ui.usdt(notional) + " USDT）");
        est.setTextColor(ok ? 0xFFEAECEF : DOWN);
    }

    // ---------------------------------------------------------------- 账户重置

    private void confirmReset() {
        new AlertDialog.Builder(this, R.style.DarkDialog)
                .setTitle("重置模拟账户")
                .setMessage("将清空余额、持仓、委托与全部交易记录，恢复为 "
                        + Ui.usdt(TradeStore.START_BALANCE) + " USDT。")
                .setPositiveButton("重置", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface dialog, int which) {
                        store.reset();
                        toast("模拟账户已重置");
                        refresh();
                        setTab(0);
                    }
                })
                .setNegativeButton("取消", null)
                .create()
                .show();
    }

    // ---------------------------------------------------------------- 小工具

    private TextView label(String s) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextColor(0xFF8A94A6);
        t.setTextSize(12);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(12);
        lp.bottomMargin = dp(6);
        t.setLayoutParams(lp);
        return t;
    }

    private android.widget.ScrollView wrapDialog(View content) {
        android.widget.ScrollView wrap = new android.widget.ScrollView(this);
        wrap.addView(content);
        return wrap;
    }

    private LinearLayout.LayoutParams cardParamsTop() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(12);
        lp.bottomMargin = dp(6);
        return lp;
    }

    private LinearLayout.LayoutParams tlp2(LinearLayout.LayoutParams base) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        lp.rightMargin = dp(6);
        return lp;
    }

    private TextView smallChip(String text) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setGravity(android.view.Gravity.CENTER);
        t.setTextSize(13);
        t.setBackgroundResource(R.drawable.tf_bg);
        t.setPadding(dp(6), dp(7), dp(6), dp(7));
        return t;
    }

    private EditText makePriceInput(String hint) {
        EditText e = new EditText(this);
        e.setHint(hint);
        e.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        e.setTextColor(0xFFEAECEF);
        e.setHintTextColor(0xFF5A6474);
        e.setBackground(getDrawable(R.drawable.input_bg));
        e.setPadding(dp(12), dp(9), dp(12), dp(9));
        e.setTextSize(15);
        return e;
    }

    /** 空 → 0；格式错 → NaN；否则数值 */
    private static double parsePrice(EditText e) {
        String s = e.getText().toString().trim();
        if (s.isEmpty()) return 0;
        try {
            double v = Double.parseDouble(s);
            return v < 0 ? Double.NaN : v;
        } catch (Exception ex) {
            return Double.NaN;
        }
    }

    private static String trimNum(double v) {
        if (v == Math.rint(v) && Math.abs(v) < 1e15) return String.valueOf((long) v);
        String s = String.format(Locale.US, "%.8f", v);
        s = s.replaceAll("0+$", "").replaceAll("\\.$", "");
        return s;
    }

    private int dp(float v) {
        return (int) (v * getResources().getDisplayMetrics().density + 0.5f);
    }

    private void toast(String s) {
        Toast.makeText(this, s, Toast.LENGTH_SHORT).show();
    }
}
