package io.github.kaboom420.binance

/**
 * HTTP method selected by the route catalogue. Callers cannot override it.
 *
 * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/products/derivatives-trading-usds-futures/general-info) · [COIN-M](https://developers.binance.com/en/docs/products/derivatives-trading-coin-futures/general-info)
 */
public enum class Verb {
    /** Retrieve data or request a private history export. */
    GET,

    /** Create a resource or submit a command. */
    POST,

    /** Update a resource, including an active user-data session. */
    PUT,

    /** Cancel orders or end the current user-data session. */
    DELETE,
}

/**
 * Communication pattern used for an [ApiOperation].
 *
 * Binance documentation · [API reference](https://developers.binance.com/en/docs/catalog)
 */
public enum class ApiSurface {
    /** One HTTP request and response. */
    REST,

    /** A correlated request and response on a persistent WebSocket connection. */
    RPC,

    /** Server-pushed events for a subscription. */
    STREAM,
}

/**
 * Authentication contract of a particular operation.
 *
 * Binance documentation · [Spot REST](https://developers.binance.com/en/docs/products/spot/rest-api) · [Spot WebSocket API](https://developers.binance.com/en/docs/products/spot/web-socket-api)
 */
public enum class ApiSecurity {
    /** The connector sends no credentials with this request. */
    PUBLIC,

    /** The API key is required without a signature. */
    API_KEY,

    /** A key and timestamp are required, without a signature. */
    TIMED_KEY,

    /** The connector signs a timestamped payload using the configured exchange key. */
    SIGNED,

    /** The operation depends on a pre-authenticated WebSocket session. */
    SESSION,

    /** The topic contains a caller-provided private listen key. */
    LISTEN_KEY,

    /** The SAPI WebSocket handshake has its own authentication protocol. */
    SAPI_STREAM,

    /** The KYC service uses its own business key and a signature over the exact JSON body. */
    KYC,

    /** The partner's OAuth bearer token is used in place of Binance exchange credentials. */
    OAUTH,
}

/**
 * A public request field. Timestamp, signature and other connector-managed fields are omitted.
 * A field marked optional can become mandatory for a specific order or product variant.
 *
 * Binance documentation · [API reference](https://developers.binance.com/en/docs/catalog)
 *
 * @property name Exact wire name, including case.
 * @property kotlinType Kotlin argument type without a nullability marker.
 * @property required Whether the upstream schema always requires this field.
 */
public class ApiParameter internal constructor(
    public val name: String,
    public val kotlinType: String,
    public val required: Boolean,
    internal val location: Char,
    private val choices: String?,
) {
    /** Values advertised by Binance, or an empty list for an open field. Enum sets can evolve. */
    public val allowedValues: List<String> get() = choices?.split(',').orEmpty()
}

/**
 * Fixed operation metadata from the versioned API reference. Select an operation through
 * [BinanceCatalog] or use a generated method. A caller cannot supply a host, arbitrary method
 * name or signing policy.
 *
 * Binance documentation · [API reference](https://developers.binance.com/en/docs/catalog)
 *
 * @property product Product that owns this operation. Equal paths can have different hosts.
 * @property surface REST, request-response WebSocket or streaming.
 * @property id Exact operation ID from the exchange specification.
 * @property verb HTTP verb, or null for a WebSocket operation.
 * @property route REST path, RPC method name or stream template before parameter substitution.
 * @property group Exchange documentation section.
 * @property security Required authentication mechanism.
 * @property permission Primary permission for production use. Order parameters can require further grants.
 */
public class ApiOperation internal constructor(
    public val product: BinanceProduct,
    public val surface: ApiSurface,
    public val id: String,
    public val verb: Verb?,
    public val route: String,
    public val group: String,
    public val security: ApiSecurity,
    public val permission: ProductionPermission?,
    internal val timing: String,
    internal val encoding: String,
    private val fields: String,
    private val choices: String,
    private val anchor: String,
) {
    /** Deep link to the public [Binance reference](https://developers.binance.com/en/docs/catalog).
     * This URL contains no credentials, account identifiers or request arguments.
     */
    public val documentationUrl: String get() {
        val section = if (group == "Other") "~" else group
        return "${referenceBases.getValue(product to surface)}/$section#$anchor"
    }

    private val parametersByName: Map<String, ApiParameter> by lazy {
        val enums = if (choices == "-") emptyMap() else choices.split(' ').associate {
            it.substringBefore('=') to it.substringAfter('=')
        }
        if (fields == "-") emptyMap() else fields.split(' ').associate { value ->
            val name = value.substringAfter('.').substringBefore(':')
            val type = value.substringAfter(':')
            name to ApiParameter(name, type.removeSuffix("?"), !type.endsWith('?'), value.first(), enums[name])
        }
    }

    /** Snapshot of the public parameter definitions in specification order. */
    public val parameters: List<ApiParameter> get() = parametersByName.values.toList()

    internal fun parameter(name: String): ApiParameter? = parametersByName[name]

    internal fun checkRegistration(expected: ApiSurface) {
        require(surface == expected && BinanceCatalog.find(product, surface, id) === this) {
            "Expected a registered $expected operation"
        }
    }

    /** A stable identifier without request values or credentials. */
    override fun toString(): String = "$product.$surface.$id"
}

/**
 * Offline lookup of all generated bindings. Accessing the catalogue never opens a connection.
 *
 * Binance documentation · [API reference](https://developers.binance.com/en/docs/catalog)
 */
public object BinanceCatalog {
    private val index: Map<Triple<BinanceProduct, ApiSurface, String>, ApiOperation> by lazy {
        buildMap {
            for ((product, block) in operationBlocks()) {
                for (line in block.lineSequence().filter { it.isNotBlank() }) {
                    val fields = line.split('|')
                    val surface = ApiSurface.valueOf(fields[0])
                    val id = fields[1]
                    val operation = ApiOperation(
                        product, surface, id, fields[2].takeUnless { it == "-" }?.let(Verb::valueOf),
                        fields[3], fields[4], ApiSecurity.valueOf(fields[5]),
                        fields[10].takeUnless { it == "-" }?.let(ProductionPermission::valueOf),
                        fields[6], fields[7], fields[8], fields[9], fields[11],
                    )
                    check(put(Triple(product, surface, id), operation) == null)
                }
            }
        }
    }

    /** A defensive snapshot of every registered operation, in source catalogue order. */
    public val operations: List<ApiOperation> get() = index.values.toList()

    /**
     * Resolve [id] in the given [product] and [surface]. Unknown operations return null.
     * IDs are case-sensitive and distinct from route paths and WebSocket method names.
     *
     * Binance documentation · [API reference](https://developers.binance.com/en/docs/catalog)
     */
    public fun find(product: BinanceProduct, surface: ApiSurface, id: String): ApiOperation? =
        index[Triple(product, surface, id)]

    internal fun require(product: BinanceProduct, surface: ApiSurface, id: String): ApiOperation =
        checkNotNull(find(product, surface, id)) { "Missing generated binding" }
}
