# 币界模拟 · 虚拟交易

![icon](docs/icon.png)

**娱乐性质的加密货币模拟交易 Android App** —— 交易所级深色行情画风，行情数据接入公开交易所实时接口，但下单、持仓、资金、盈亏全部为本地模拟。

📦 **下载 APK**：[Releases](https://github.com/wangzi5151/btc-sim/releases/latest) ·或许可克隆后执行 `bash build.sh` 自行构建

## 免责声明行为（按需求）

- **只在开屏弹一次**：`SplashActivity` 启动即弹出不可跳过的说明弹窗，
  告知"模拟交易 / 不涉及真实资金"，点"我知道了"进入主界面。
- 进入主界面后**不再出现任何重复提醒**（顶部只有一个静态"模拟盘"小标签，非弹窗）。

## 功能清单

### 行情页
- 12 个币种行情条（BTC/ETH/SOL/BNB/XRP/DOGE/ADA/AVAX/LINK/LTC/DOT/NEAR），横滑切换
- 实时价格、24h 涨跌幅、24h 高/低/成交额
- **K线图**：蜡烛 + MA7/MA25 + 成交量 + 最新价虚线标签
  - **左右拖动回看历史**（回看中显示角标，点按返回最新）
  - **双指缩放**（12~160 根）
  - **长按**呼出十字光标，查看 OHLC/涨跌/时间
- 周期切换：1m / 5m / 15m / 1h / 4h / 1D（真实周期数据）
- **买卖盘口**：7 档 + 累计深度条 + 价差行
- **最新成交 tape**：逐笔成交（时间/价格/数量，主动买卖红绿区分）
- **下单**：市价开仓 / 限价委托，杠杆 1–20x，保证金快捷档，止盈止损（选填）
  - 方向校验（多单止盈须高于开仓价等），预估可开数量实时刷新

### 持仓页（底部角标显示笔数）
- **限价委托列表**：委托价/保证金/数量/止盈止损，价格触发自动成交（Toast 提示），可撤单
- **持仓卡片**：多空方向、杠杆、浮盈浮亏与收益率、开仓/标记价、数量、保证金、
  **预估强平价**、止盈止损价，支持：
  - 一键**平仓**
  - **止盈止损** 设置 / 清除（触发后自动按最新价平仓，Toast 提示）
- 自动强平：浮亏达保证金 -95%（与显示的强平价一致）
- 汇总：持仓权益 / 可用余额 / 浮动盈亏

### 资产页
- 总权益、可用余额、持仓保证金、累计盈亏
- 统计：交易笔数、**胜率**、强平次数
- 交易记录：开仓/平仓/止盈/止损/强平全history，含盈亏与收益率
- **游戏模式切换**（见下）
- **重置模拟账户**（确认弹窗，恢复 100,000 USDT）

## 游戏模式

在「资产页 → 游戏模式」切换，头部显示当前模式角标。**行情数据始终真实**，
模式只修正虚拟账户的盈亏结果（修正量随持仓 30 秒线性生效，开仓瞬间无突兀数字）：

| 模式 | 规则 |
|---|---|
| **普通** | 完全按行情盈亏，可能亏损，也可能被强平 |
| **巴菲特** | 只要开仓就必赚：浮盈有保底（+3%~8% 保证金）、平仓必为正、永不强平；真实盈利不会被吞掉 |
| **赌神** | 按开仓顺序 5 笔一循环：**前 4 笔必亏**（-10%~-30% 保证金），**第 5 笔必大赚**（+120%~+300%）；真实大亏仍保留，大赚单不会被强平 |

- 效果在**开仓时确定**并随持仓保存，中途切换模式不影响已持仓位
- 持仓卡显示模式角标（巴菲护航 / 赌神·连跪 / 赌神·大赚），下单弹窗同步提示
- 赌神模式重置账户会清空循环计数，模式选择保留

虚拟初始资金 100,000 USDT，手续费 0.05%，全部数据本地持久化（SharedPreferences）。

## 实时数据源（四级降级，全部免密钥）

1. `api.binance.com`（ticker / klines / depth / **trades**）
2. `data-api.binance.vision`（Binance 官方行情镜像）
3. `api.mexc.com`（Binance 兼容接口）
4. `api.gateio.ws/api/v4`（tickers / candlesticks / order_book / **trades**）
5. 全部失败 → **本地随机游走模拟 + 模拟成交流**（界面标注"○ 本地模拟数据"）

轮询周期 3s，K线按所选周期拉取（30s 刷新或切换周期时立即刷新），
网络请求在后台线程，gzip 解压，带 5–6s 超时。

## 构建

无需 Gradle，纯命令行（本机为 ARM64 Linux，工具链来自系统包 + android.jar）：

```bash
bash build.sh
# 产物: build/btcsim-debug.apk （已 v2/v3 签名的 debug 包）
```

流程：`aapt2 compile/link(生成R.java) → javac(-source 8, bootclasspath android.jar) → dx → zipalign → apksigner`

依赖：`aapt2`、`zipalign`（android-sdk-build-tools）、`apksigner`、`dalvik-exchange`(dx)、JDK17、`android.jar`（位于 `/tmp/sdk/platforms/android-34/`）。

## 目录

```
app/AndroidManifest.xml      清单（INTERNET 权限，竖屏，两个 Activity）
app/res/                     布局 / 颜色 / 样式 / drawable / 启动图标(PNG)
app/src/com/btcworld/sim/
  SplashActivity.java        开屏 + 唯一一次免责声明弹窗
  MainActivity.java          三页主界面 + 下单/止盈止损/重置弹窗
  MarketEngine.java          行情引擎：实时接口轮询 + 降级模拟 + K线聚合
  CandlestickChartView.java  自绘K线图（拖动/缩放/长按光标）
  OrderBookView.java         自绘盘口深度
  RecentTradesView.java      自绘最新成交流
  TradeStore.java            虚拟资金/委托/持仓/记录 + 持久化 + 强平
  Order.java / Position.java / Coin.java / Candle.java / Ui.java
tools/gen_icon.py            启动图标生成器
build.sh                     一键构建
```
