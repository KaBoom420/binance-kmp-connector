# Product catalogue

[Quick start](../README.md#quick-start) · [Access](access.md) · [Futures helpers](coverage.md)

The table is built from the pinned [Binance API reference](https://developers.binance.com/en/docs/catalog).
Counts refer to named bindings, including restricted methods. They do not measure verified trading
access. See [testing](testing.md) for what was exercised with live public data.

| Product | Client property | REST | WebSocket RPC | Streams |
| --- | --- | ---: | ---: | ---: |
| Spot Trading | `spot` | [48](../src/commonMain/kotlin/io/github/kaboom420/binance/generated/SpotApi.kt) | [55](../src/commonMain/kotlin/io/github/kaboom420/binance/generated/SpotSocket.kt) | [15](../src/commonMain/kotlin/io/github/kaboom420/binance/generated/SpotChannels.kt) |
| Futures (USDⓈ-M) | `usdFutures` | [95](../src/commonMain/kotlin/io/github/kaboom420/binance/generated/UsdFuturesApi.kt) | [18](../src/commonMain/kotlin/io/github/kaboom420/binance/generated/UsdFuturesSocket.kt) | [20](../src/commonMain/kotlin/io/github/kaboom420/binance/generated/UsdFuturesChannels.kt) |
| Futures (COIN-M) | `coinFutures` | [70](../src/commonMain/kotlin/io/github/kaboom420/binance/generated/CoinFuturesApi.kt) | [12](../src/commonMain/kotlin/io/github/kaboom420/binance/generated/CoinFuturesSocket.kt) | [19](../src/commonMain/kotlin/io/github/kaboom420/binance/generated/CoinFuturesChannels.kt) |
| Options | `options` | [44](../src/commonMain/kotlin/io/github/kaboom420/binance/generated/OptionsApi.kt) | — | [10](../src/commonMain/kotlin/io/github/kaboom420/binance/generated/OptionsChannels.kt) |
| Margin | `margin` | [70](../src/commonMain/kotlin/io/github/kaboom420/binance/generated/MarginApi.kt) | — | — |
| Wallet | `wallet` | [51](../src/commonMain/kotlin/io/github/kaboom420/binance/generated/WalletApi.kt) | — | — |
| Convert | `convert` | [9](../src/commonMain/kotlin/io/github/kaboom420/binance/generated/ConvertApi.kt) | — | — |
| Portfolio Margin | `portfolioMargin` | [114](../src/commonMain/kotlin/io/github/kaboom420/binance/generated/PortfolioMarginApi.kt) | — | — |
| Portfolio Margin Pro | `portfolioMarginPro` | [25](../src/commonMain/kotlin/io/github/kaboom420/binance/generated/PortfolioMarginProApi.kt) | — | — |
| Algo Trading | `algo` | [12](../src/commonMain/kotlin/io/github/kaboom420/binance/generated/AlgoApi.kt) | — | — |
| Copy Trading | `copyTrading` | [2](../src/commonMain/kotlin/io/github/kaboom420/binance/generated/CopyTradingApi.kt) | — | — |
| Institutional Loan | `institutionalLoan` | [16](../src/commonMain/kotlin/io/github/kaboom420/binance/generated/InstitutionalLoanApi.kt) | — | — |
| Alpha Trading | `alpha` | [6](../src/commonMain/kotlin/io/github/kaboom420/binance/generated/AlphaApi.kt) | — | [13](../src/commonMain/kotlin/io/github/kaboom420/binance/generated/AlphaChannels.kt) |
| HK Stocks Trading | `hkStocks` | [20](../src/commonMain/kotlin/io/github/kaboom420/binance/generated/HkStocksApi.kt) | — | — |
| FPSL | `fpsl` | [8](../src/commonMain/kotlin/io/github/kaboom420/binance/generated/FpslApi.kt) | — | — |
| Stock Option Trading | `stockOptions` | [18](../src/commonMain/kotlin/io/github/kaboom420/binance/generated/StockOptionsApi.kt) | — | [1](../src/commonMain/kotlin/io/github/kaboom420/binance/generated/StockOptionsChannels.kt) |
| Stocks Trading | `stocks` | [18](../src/commonMain/kotlin/io/github/kaboom420/binance/generated/StocksApi.kt) | — | [7](../src/commonMain/kotlin/io/github/kaboom420/binance/generated/StocksChannels.kt) |
| Sub Account | `subAccount` | [50](../src/commonMain/kotlin/io/github/kaboom420/binance/generated/SubAccountApi.kt) | — | — |
| Spot Block Matching | `blockMatching` | [7](../src/commonMain/kotlin/io/github/kaboom420/binance/generated/BlockMatchingApi.kt) | — | — |
| VIP Service | `vipService` | [12](../src/commonMain/kotlin/io/github/kaboom420/binance/generated/VipServiceApi.kt) | — | — |
| Portfolio Account | `portfolioAccount` | [9](../src/commonMain/kotlin/io/github/kaboom420/binance/generated/PortfolioAccountApi.kt) | — | — |
| Link Plus | `linkPlus` | [8](../src/commonMain/kotlin/io/github/kaboom420/binance/generated/LinkPlusApi.kt) | — | — |
| Crypto-As-A-Service (CAAS) | `caas` | [35](../src/commonMain/kotlin/io/github/kaboom420/binance/generated/CaasApi.kt) | — | — |
| Crypto-As-A-Service (CAAS) Markup | `vipCaas` | [10](../src/commonMain/kotlin/io/github/kaboom420/binance/generated/VipCaasApi.kt) | — | — |
| KYC SaaS | `kyc` | [12](../src/commonMain/kotlin/io/github/kaboom420/binance/generated/KycApi.kt) | — | — |
| OMS Toolkit | `oms` | [23](../src/commonMain/kotlin/io/github/kaboom420/binance/generated/OmsApi.kt) | — | — |
| Staking | `staking` | [37](../src/commonMain/kotlin/io/github/kaboom420/binance/generated/StakingApi.kt) | — | — |
| Crypto Loan | `cryptoLoan` | [12](../src/commonMain/kotlin/io/github/kaboom420/binance/generated/CryptoLoanApi.kt) | — | — |
| VIP Loan | `vipLoan` | [14](../src/commonMain/kotlin/io/github/kaboom420/binance/generated/VipLoanApi.kt) | — | — |
| C2C | `c2c` | [1](../src/commonMain/kotlin/io/github/kaboom420/binance/generated/C2cApi.kt) | — | — |
| Fiat | `fiat` | [5](../src/commonMain/kotlin/io/github/kaboom420/binance/generated/FiatApi.kt) | — | — |
| Gift Card | `giftCard` | [6](../src/commonMain/kotlin/io/github/kaboom420/binance/generated/GiftCardApi.kt) | — | — |
| Rebate | `rebate` | [1](../src/commonMain/kotlin/io/github/kaboom420/binance/generated/RebateApi.kt) | — | — |
| Simple Earn | `simpleEarn` | [41](../src/commonMain/kotlin/io/github/kaboom420/binance/generated/SimpleEarnApi.kt) | — | — |
| Discount Buy | `discountBuy` | [4](../src/commonMain/kotlin/io/github/kaboom420/binance/generated/DiscountBuyApi.kt) | — | — |
| Dual Investment | `dualInvestment` | [4](../src/commonMain/kotlin/io/github/kaboom420/binance/generated/DualInvestmentApi.kt) | — | — |
| Pay | `pay` | [1](../src/commonMain/kotlin/io/github/kaboom420/binance/generated/PayApi.kt) | — | — |
| Prediction Trading | `prediction` | [36](../src/commonMain/kotlin/io/github/kaboom420/binance/generated/PredictionApi.kt) | — | [15](../src/commonMain/kotlin/io/github/kaboom420/binance/generated/PredictionChannels.kt) |
| **38 products** | | **954** | **85** | **100** |

The [operation manifest](../catalog/operations.tsv) contains paths, field names, locations, types,
authentication and client-side permission requirements. Each entry has a matching Kotlin method.
The [source manifest](../catalog/sources.tsv) pins the public schema files by SHA-256.
See [how to verify the catalogue](../catalog/README.md).
