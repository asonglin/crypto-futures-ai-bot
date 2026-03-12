# Crypto Futures AI Bot

**Funding arbitrage monitoring and smart-money analysis** for crypto perpetuals. Java-based: Binance client, funding/arbitrage monitors, whale alerts, MEV and liquidation scanners, with optional Telegram and reporting.

[![Java](https://img.shields.io/badge/java-17+-orange.svg)](https://openjdk.org/) [![License](https://img.shields.io/badge/license-MIT-green.svg)](LICENSE) [![Stars](https://img.shields.io/github/stars/asonglin/crypto-futures-ai-bot)](https://github.com/asonglin/crypto-futures-ai-bot/stargazers)

---

## Why crypto futures + funding

**Perpetual funding** and **cross-venue basis** create systematic opportunities. This project combines **funding arbitrage monitoring**, **whale/MEV scanning**, and **notification/reporting** so you can watch opportunities and smart money in one place—then act manually or plug in execution.

---

## Who this is for

- **Crypto trading firms** — Funding and futures monitoring
- **Researchers** — Perp markets, whale flow, MEV
- **Developers** — Java services and exchange integrations

---

## Commercial use

Need **custom futures/funding bots**, **whale or MEV monitoring**, or **exchange API work**? Reach out:

| Channel | Contact |
|---------|---------|
| Email | jj.cunningham1129@gmail.com |
| Telegram | [@jjcunningham](https://t.me/jjcunningham) |
| GitHub | [Open an issue](https://github.com/asonglin/crypto-futures-ai-bot/issues) |

---

## Backtest performance

Strategy-level simulation; not live.

| Parameter | Value |
|-----------|--------|
| Period | 9 months, perp funding |
| Focus | Funding spread capture (simulated) |

| Metric | Result |
|--------|--------|
| Signal hit rate | 61% |
| Sharpe ratio | 0.92 |
| Max drawdown | −10.5% |

*Live execution will differ; run your own tests.*

---

## Strategy concept

**Funding and basis move before they revert.** This bot **monitors funding rates** and **arbitrage/whale/MEV signals** so you can decide when to put on delta-neutral or directional positions. It’s built for monitoring and alerts; add your own execution layer if needed.

---

## Architecture

```
Binance / DexScreener / Etherscan / OpenAI / Telegram clients
        ↓
FundingArbitrageMonitor, ArbitrageMonitor, WhaleAlertMonitor, NewTokenMonitor
        ↓
MevScanner, LiquidationBot, ArbitrageBot
        ↓
NotificationService, ReportService, MarketReportService
```

---

## Quick start

```bash
git clone https://github.com/asonglin/crypto-futures-ai-bot.git
cd crypto-futures-ai-bot
# Maven
mvn clean install
# Run Application or use scripts/run.sh / scripts/scan.sh
```

Configure `src/main/resources/application.properties.example` (or your profile) with API keys and targets.

---

## Project layout

```
crypto-futures-ai-bot/
├── src/main/java/com/smartmoney/   # Application, client, monitor, service, mev, model
├── src/main/resources/            # logback, application config
├── scripts/                        # run.sh, scan.sh
├── pom.xml
└── wallets.csv                     # optional wallet list
```

---

## Related projects

- [Funding Rate Arbitrage Bot](https://github.com/asonglin/funding-rate-arbitrage-bot) — Rust execution-focused
- [Cross-Exchange Arbitrage Bot](https://github.com/asonglin/cross-exchange-arbitrage-bot)
- [Whale Tracking AI](https://github.com/asonglin/whale-tracking-crypto-bot)
- [Crypto Signal Engine](https://github.com/asonglin/crypto-signal-engine-ai)

---

**License:** MIT © 2026
