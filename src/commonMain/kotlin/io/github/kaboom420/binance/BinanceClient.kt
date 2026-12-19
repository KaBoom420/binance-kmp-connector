package io.github.kaboom420.binance

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

/**
 * Coroutine client for the Binance product catalogue. Reuse an instance to share its connection
 * pool. All clients block real orders by default. [liveTrading] creates a separate trading client.
 * Always close a client after the last request or stream collector has finished.
 *
 * The connector does not submit requests on construction, load credentials from disk or change
 * server-side permissions. Unsupported Demo operations fail before a connection is opened.
 *
 * Binance documentation · [API reference](https://developers.binance.com/en/docs/catalog)
 */
public class BinanceClient internal constructor(
    internal val config: ApiConfig,
    internal val transport: Transport,
) : AutoCloseable {
    /** Open no connections until a consumer performs a request or collects a stream. */
    public constructor(config: ApiConfig = ApiConfig()) : this(config, KtorTransport())

    /** Use [credentials] for production reads. Real orders and account changes remain disabled. */
    public constructor(credentials: Credentials) : this(ApiConfig(credentials = credentials))

    private val closed = MutableStateFlow(false)
    private val rest = CatalogRest(config, transport)

    /** Host policy selected at construction. */
    public val environment: Environment get() = config.environment

    /**
     * True when this client locally permits production trading. The exchange may still reject a
     * request. Reading this flag never makes an API call.
     */
    public val liveTradingEnabled: Boolean get() =
        environment == Environment.PRODUCTION && ProductionPermission.TRADING in config.productionAccess

    /** Factories for explicitly scoped trading and simulation. */
    public companion object {
        /**
         * Enable order placement, amendment, cancellation and conversion on a funded account.
         * This factory does not enable withdrawals, transfers, borrowing or account configuration.
         *
         * Binance documentation · [Spot REST](https://developers.binance.com/en/docs/products/spot/rest-api) · [USDⓈ-M](https://developers.binance.com/en/docs/products/derivatives-trading-usds-futures/general-info) · [COIN-M](https://developers.binance.com/en/docs/products/derivatives-trading-coin-futures/general-info)
         *
         * @param credentials Signing credentials issued for the production account.
         * @return A separate client scoped to trading. Construction does not send an order.
         * @throws IllegalArgumentException When the credentials cannot sign.
         */
        public fun liveTrading(credentials: Credentials): BinanceClient = BinanceClient(fundedConfig(credentials))

        /**
         * Connect only to supported virtual trading hosts.
         *
         * Binance documentation · [Spot Demo](https://developers.binance.com/en/docs/products/spot/demo-mode/general-info) · [USDⓈ-M](https://developers.binance.com/en/docs/products/derivatives-trading-usds-futures/quick-start) · [COIN-M](https://developers.binance.com/en/docs/products/derivatives-trading-coin-futures/quick-start)
         *
         * @param credentials Optional Demo account credentials. Never supply production keys here.
         */
        public fun demo(credentials: Credentials? = null): BinanceClient =
            BinanceClient(ApiConfig(environment = Environment.DEMO, credentials = credentials))

        internal fun fundedConfig(credentials: Credentials): ApiConfig = ApiConfig(
            credentials = credentials.requireSigner(),
            productionAccess = ProductionAccess.allow(ProductionPermission.TRADING),
        )
    }

    /**
     * Spot Trading operations.
     *
     * Binance documentation · [Spot Trading](https://developers.binance.com/en/docs/catalog/core-trading-spot-trading/api/rest-api)
     */
    public val spot: SpotApi = SpotApi(this)

    /**
     * Futures (USDⓈ-M) operations.
     *
     * Binance documentation · [Futures (USDⓈ-M)](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api)
     */
    public val usdFutures: UsdFuturesApi = UsdFuturesApi(this)

    /**
     * Futures (COIN-M) operations.
     *
     * Binance documentation · [Futures (COIN-M)](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/rest-api)
     */
    public val coinFutures: CoinFuturesApi = CoinFuturesApi(this)

    /**
     * Select a Futures service at runtime. Both services belong to this client. Close the parent
     * only after all consumers have finished. For a known product, [usdFutures] or [coinFutures]
     * also exposes each product's generated REST methods and WebSocket API.
     *
     * @param product [BinanceProduct.USD_FUTURES] or [BinanceProduct.COIN_FUTURES].
     * @throws IllegalArgumentException If a different product is selected.
     * @see <a href="https://developers.binance.com/en/docs/catalog">Binance product catalogue</a>
     */
    public fun futures(product: BinanceProduct): FuturesApi = when (product) {
        BinanceProduct.USD_FUTURES -> usdFutures
        BinanceProduct.COIN_FUTURES -> coinFutures
        else -> throw IllegalArgumentException("Expected a Futures product")
    }


    /**
     * Options operations.
     *
     * Binance documentation · [Options](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-options/api/rest-api)
     */
    public val options: OptionsApi = OptionsApi(this)

    /**
     * Margin operations.
     *
     * Binance documentation · [Margin](https://developers.binance.com/en/docs/catalog/core-trading-margin-trading/api/rest-api)
     */
    public val margin: MarginApi = MarginApi(this)

    /**
     * Wallet operations.
     *
     * Binance documentation · [Wallet](https://developers.binance.com/en/docs/catalog/core-trading-wallet/api/rest-api)
     */
    public val wallet: WalletApi = WalletApi(this)

    /**
     * Convert operations.
     *
     * Binance documentation · [Convert](https://developers.binance.com/en/docs/catalog/core-trading-convert/api/rest-api)
     */
    public val convert: ConvertApi = ConvertApi(this)

    /**
     * Portfolio Margin operations.
     *
     * Binance documentation · [Portfolio Margin](https://developers.binance.com/en/docs/catalog/advanced-trading-derivatives-trading-portfolio-margin/api/rest-api)
     */
    public val portfolioMargin: PortfolioMarginApi = PortfolioMarginApi(this)

    /**
     * Portfolio Margin Pro operations.
     *
     * Binance documentation · [Portfolio Margin Pro](https://developers.binance.com/en/docs/catalog/advanced-trading-derivatives-trading-portfolio-margin-pro/api/rest-api)
     */
    public val portfolioMarginPro: PortfolioMarginProApi = PortfolioMarginProApi(this)

    /**
     * Algo Trading operations.
     *
     * Binance documentation · [Algo Trading](https://developers.binance.com/en/docs/catalog/advanced-trading-algo-trading/api/rest-api)
     */
    public val algo: AlgoApi = AlgoApi(this)

    /**
     * Copy Trading operations.
     *
     * Binance documentation · [Copy Trading](https://developers.binance.com/en/docs/catalog/advanced-trading-copy-trading/api/rest-api)
     */
    public val copyTrading: CopyTradingApi = CopyTradingApi(this)

    /**
     * Institutional Loan operations.
     *
     * Binance documentation · [Institutional Loan](https://developers.binance.com/en/docs/catalog/advanced-trading-institutional-loan/api/rest-api)
     */
    public val institutionalLoan: InstitutionalLoanApi = InstitutionalLoanApi(this)

    /**
     * Alpha Trading operations.
     *
     * Binance documentation · [Alpha Trading](https://developers.binance.com/en/docs/catalog/advanced-trading-alpha-trading/api/rest-api)
     */
    public val alpha: AlphaApi = AlphaApi(this)

    /**
     * HK Stocks Trading operations.
     *
     * Binance documentation · [HK Stocks Trading](https://developers.binance.com/en/docs/catalog/advanced-trading-hk-stocks-trading/api/rest-api)
     */
    public val hkStocks: HkStocksApi = HkStocksApi(this)

    /**
     * FPSL operations.
     *
     * Binance documentation · [FPSL](https://developers.binance.com/en/docs/catalog/advanced-trading-fpsl/api/rest-api)
     */
    public val fpsl: FpslApi = FpslApi(this)

    /**
     * Stock Option Trading operations.
     *
     * Binance documentation · [Stock Option Trading](https://developers.binance.com/en/docs/catalog/advanced-trading-stock-option-trading/api/rest-api)
     */
    public val stockOptions: StockOptionsApi = StockOptionsApi(this)

    /**
     * Stocks Trading operations.
     *
     * Binance documentation · [Stocks Trading](https://developers.binance.com/en/docs/catalog/advanced-trading-stocks-trading/api/rest-api)
     */
    public val stocks: StocksApi = StocksApi(this)

    /**
     * Sub Account operations.
     *
     * Binance documentation · [Sub Account](https://developers.binance.com/en/docs/catalog/vip-and-institutional-sub-account/api/rest-api)
     */
    public val subAccount: SubAccountApi = SubAccountApi(this)

    /**
     * Spot Block Matching operations.
     *
     * Binance documentation · [Spot Block Matching](https://developers.binance.com/en/docs/catalog/vip-and-institutional-spot-block-matching/api/rest-api)
     */
    public val blockMatching: BlockMatchingApi = BlockMatchingApi(this)

    /**
     * VIP Service operations.
     *
     * Binance documentation · [VIP Service](https://developers.binance.com/en/docs/catalog/vip-and-institutional-vip-service/api/rest-api)
     */
    public val vipService: VipServiceApi = VipServiceApi(this)

    /**
     * Portfolio Account operations.
     *
     * Binance documentation · [Portfolio Account](https://developers.binance.com/en/docs/catalog/vip-and-institutional-portfolio-account/api/rest-api)
     */
    public val portfolioAccount: PortfolioAccountApi = PortfolioAccountApi(this)

    /**
     * Link Plus operations.
     *
     * Binance documentation · [Link Plus](https://developers.binance.com/en/docs/catalog/vip-and-institutional-link-plus/api/rest-api)
     */
    public val linkPlus: LinkPlusApi = LinkPlusApi(this)

    /**
     * Crypto-As-A-Service (CAAS) operations.
     *
     * Binance documentation · [Crypto-As-A-Service (CAAS)](https://developers.binance.com/en/docs/catalog/vip-and-institutional-caas/api/rest-api)
     */
    public val caas: CaasApi = CaasApi(this)

    /**
     * Crypto-As-A-Service (CAAS) Markup operations.
     *
     * Binance documentation · [Crypto-As-A-Service (CAAS) Markup](https://developers.binance.com/en/docs/catalog/vip-and-institutional-vip-caas/api/rest-api)
     */
    public val vipCaas: VipCaasApi = VipCaasApi(this)

    /**
     * KYC SaaS operations.
     *
     * Binance documentation · [KYC SaaS](https://developers.binance.com/en/docs/catalog/vip-and-institutional-kyc-saas/api/rest-api)
     */
    public val kyc: KycApi = KycApi(this)

    /**
     * OMS Toolkit operations.
     *
     * Binance documentation · [OMS Toolkit](https://developers.binance.com/en/docs/catalog/vip-and-institutional-oms/api/rest-api)
     */
    public val oms: OmsApi = OmsApi(this)

    /**
     * Staking operations.
     *
     * Binance documentation · [Staking](https://developers.binance.com/en/docs/catalog/investment-and-services-staking/api/rest-api)
     */
    public val staking: StakingApi = StakingApi(this)

    /**
     * Crypto Loan operations.
     *
     * Binance documentation · [Crypto Loan](https://developers.binance.com/en/docs/catalog/investment-and-services-crypto-loan/api/rest-api)
     */
    public val cryptoLoan: CryptoLoanApi = CryptoLoanApi(this)

    /**
     * VIP Loan operations.
     *
     * Binance documentation · [VIP Loan](https://developers.binance.com/en/docs/catalog/investment-and-services-vip-loan/api/rest-api)
     */
    public val vipLoan: VipLoanApi = VipLoanApi(this)

    /**
     * C2C operations.
     *
     * Binance documentation · [C2C](https://developers.binance.com/en/docs/catalog/investment-and-services-c2-c/api/rest-api)
     */
    public val c2c: C2cApi = C2cApi(this)

    /**
     * Fiat operations.
     *
     * Binance documentation · [Fiat](https://developers.binance.com/en/docs/catalog/investment-and-services-fiat/api/rest-api)
     */
    public val fiat: FiatApi = FiatApi(this)

    /**
     * Gift Card operations.
     *
     * Binance documentation · [Gift Card](https://developers.binance.com/en/docs/catalog/investment-and-services-gift-card/api/rest-api)
     */
    public val giftCard: GiftCardApi = GiftCardApi(this)

    /**
     * Rebate operations.
     *
     * Binance documentation · [Rebate](https://developers.binance.com/en/docs/catalog/investment-and-services-rebate/api/rest-api)
     */
    public val rebate: RebateApi = RebateApi(this)

    /**
     * Simple Earn operations.
     *
     * Binance documentation · [Simple Earn](https://developers.binance.com/en/docs/catalog/investment-and-services-simple-earn/api/rest-api)
     */
    public val simpleEarn: SimpleEarnApi = SimpleEarnApi(this)

    /**
     * Discount Buy operations.
     *
     * Binance documentation · [Discount Buy](https://developers.binance.com/en/docs/catalog/investment-and-services-discount-buy/api/rest-api)
     */
    public val discountBuy: DiscountBuyApi = DiscountBuyApi(this)

    /**
     * Dual Investment operations.
     *
     * Binance documentation · [Dual Investment](https://developers.binance.com/en/docs/catalog/investment-and-services-dual-investment/api/rest-api)
     */
    public val dualInvestment: DualInvestmentApi = DualInvestmentApi(this)

    /**
     * Pay operations.
     *
     * Binance documentation · [Pay](https://developers.binance.com/en/docs/catalog/investment-and-services-pay/api/rest-api)
     */
    public val pay: PayApi = PayApi(this)

    /**
     * Prediction Trading operations.
     *
     * Binance documentation · [Prediction Trading](https://developers.binance.com/en/docs/catalog/web3-wallet-prediction-trading/api/rest-api)
     */
    public val prediction: PredictionApi = PredictionApi(this)

    /**
     * Invoke a registered REST operation by descriptor. Prefer the named product methods for
     * compile-time arguments. Omit the timestamp, signature and receive window.
     *
     * Binance documentation · [API reference](https://developers.binance.com/en/docs/catalog)
     *
     * @param operation REST entry returned by [BinanceCatalog.find].
     * @param parameters Unencoded field values keyed by their case-sensitive wire names.
     * @return Original response JSON plus HTTP rate-limit counters.
     * @throws BinanceException.AccessDenied When a production permission is missing.
     * @throws BinanceException.Rejected On a server rejection or non-success HTTP status.
     * @throws BinanceException.Transport When the outcome is unknown. Reconcile before resubmitting.
     */
    public suspend fun request(
        operation: ApiOperation,
        parameters: JsonObject = JsonObject(emptyMap()),
    ): BinanceResponse<JsonElement> {
        ensureOpen()
        return rest.call(operation, parameters)
    }

    /**
     * Collect one or more subscriptions, grouping compatible channels on a single connection.
     * No automatic reconnection or replay is performed. A disconnect ends the flow with an error.
     *
     * Binance documentation · [Spot streams](https://developers.binance.com/en/docs/products/spot/web-socket-streams) · [USDⓈ-M](https://developers.binance.com/en/docs/products/derivatives-trading-usds-futures/websocket-market-streams/Connect) · [COIN-M](https://developers.binance.com/en/docs/products/derivatives-trading-coin-futures/websocket-market-streams/Connect)
     *
     * @param first Topic from [Channels].
     * @param others Additional topics. Duplicate subscriptions are rejected.
     * @return A cold flow. Each collector owns its own WebSocket connections.
     */
    public fun stream(first: StreamTopic, vararg others: StreamTopic): Flow<TopicEvent> =
        marketStream(this, listOf(first, *others))

    internal fun ensureOpen() {
        check(!closed.value) { "BinanceClient is closed" }
    }

    /** Release the connection pool and cancel open sockets. Repeated calls are harmless. */
    override fun close() {
        if (closed.compareAndSet(expect = false, update = true)) transport.close()
    }
}
