package com.seekershield.data

enum class RiskVerdict { SAFE, CAUTION, HIGH_RISK, DANGER }

data class RiskFlag(
    val id: String,
    val severity: String,
    val title: String,
    val detail: String,
)

data class RiskAssessment(
    val score: Int,
    val verdict: RiskVerdict,
    val summary: String,
    val flags: List<RiskFlag>,
    val positives: List<String>,
)

data class MintSecurityInfo(
    val program: String,
    val decimals: Int,
    val supply: String,
    val mintAuthority: String?,
    val freezeAuthority: String?,
    val top1HolderPct: Double?,
    val top10HolderPct: Double?,
)

data class TokenAuditResult(
    val mint: String,
    val name: String,
    val symbol: String,
    val priceUsd: Double,
    val priceFiat: Double,
    val fiatCode: String,
    val fdvUsd: Double,
    val totalReserveUsd: Double,
    val volume24hUsd: Double,
    val priceChange24h: Double,
    val topPoolName: String?,
    val topPoolDex: String?,
    val poolCreatedAt: String?,
    val buys24h: Int,
    val sells24h: Int,
    val mintSecurity: MintSecurityInfo?,
    val risk: RiskAssessment,
    val attribution: String = "Data powered by CoinGecko API",
)

data class TrendingPool(
    val mint: String,
    val name: String,
    val dexId: String,
    val priceUsd: Double,
    val reserveUsd: Double,
    val volume24hUsd: Double,
    val priceChange24h: Double,
    val buys24h: Int,
    val sells24h: Int,
)

data class FiatPayQuote(
    val fiatCode: String,
    val fiatAmount: Double,
    val amountUsd: Double,
    val mint: String,
    val symbol: String,
    val tokenPriceUsd: Double,
    val tokenAmount: Double,
    val liquidityUsd: Double,
    val liquiditySufficient: Boolean,
    val estimatedImpactPct: Double,
    val solanaPayUri: String,
    val attribution: String = "Data powered by CoinGecko API",
)

data class PriceAlertRule(
    val id: String,
    val mint: String,
    val symbol: String,
    val direction: String, // "ABOVE" or "BELOW"
    val targetUsd: Double,
    val lastCheckedUsd: Double? = null,
    val triggered: Boolean = false,
)

data class WalletSummary(
    val address: String,
    val cluster: String,
    val solBalance: Double,
    val solPriceUsd: Double,
    val solChange24h: Double,
    val totalUsd: Double,
    val totalFiat: Double,
    val fiatCode: String,
    val splTokenCount: Int,
    val hasSeekerGenesisToken: Boolean,
    val attribution: String = "Data powered by CoinGecko API",
)

data class ParsedSolanaInput(
    val mint: String? = null,
    val recipient: String? = null,
    val amount: Double? = null,
    val label: String? = null,
    val isSolanaPayUri: Boolean = false,
)
