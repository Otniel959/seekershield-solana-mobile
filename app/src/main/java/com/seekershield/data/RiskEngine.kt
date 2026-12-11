package com.seekershield.data

import java.time.Instant
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

object RiskEngine {

    fun compute(
        totalReserveUsd: Double,
        volume24hUsd: Double,
        poolCreatedAtIso: String?,
        buys24h: Int,
        sells24h: Int,
        mintSecurity: MintSecurityInfo?,
        nowEpochMs: Long = System.currentTimeMillis(),
    ): RiskAssessment {
        var score = 100
        val flags = mutableListOf<RiskFlag>()
        val positives = mutableListOf<String>()

        if (mintSecurity != null) {
            if (!mintSecurity.mintAuthority.isNullOrBlank()) {
                score -= 30
                flags += RiskFlag(
                    id = "MINT_AUTHORITY_ACTIVE",
                    severity = "HIGH",
                    title = "Mint authority active",
                    detail = "Issuer can mint unlimited new tokens (${mintSecurity.mintAuthority.take(6)}…).",
                )
            } else {
                positives += "Mint authority revoked (fixed supply)"
            }

            if (!mintSecurity.freezeAuthority.isNullOrBlank()) {
                score -= 22
                flags += RiskFlag(
                    id = "FREEZE_AUTHORITY_ACTIVE",
                    severity = "HIGH",
                    title = "Freeze authority active",
                    detail = "Issuer can freeze token accounts and prevent selling.",
                )
            } else {
                positives += "Freeze authority revoked"
            }

            val top1 = mintSecurity.top1HolderPct
            val top10 = mintSecurity.top10HolderPct
            if (top1 != null && top1 >= 45.0) {
                score -= 25
                flags += RiskFlag(
                    id = "SINGLE_WHALE",
                    severity = "HIGH",
                    title = "Single wallet holds ${"%.1f".format(top1)}%",
                    detail = "Extreme single-account concentration — verify LP/burn lock.",
                )
            } else if (top10 != null && top10 >= 65.0) {
                score -= 15
                flags += RiskFlag(
                    id = "TOP10_CONCENTRATION",
                    severity = "MEDIUM",
                    title = "Top 10 wallets hold ${"%.1f".format(top10)}%",
                    detail = "High holder concentration increases sudden dump risk.",
                )
            } else if (top10 != null) {
                positives += "Healthy holder distribution (top 10 hold ${"%.1f".format(top10)}%)"
            }
        }

        when {
            totalReserveUsd <= 0.0 -> {
                score -= 35
                flags += RiskFlag(
                    id = "NO_LIQUIDITY",
                    severity = "CRITICAL",
                    title = "No measurable DEX liquidity",
                    detail = "CoinGecko reports no active Solana pool liquidity.",
                )
            }
            totalReserveUsd < 10_000.0 -> {
                score -= 28
                flags += RiskFlag(
                    id = "THIN_LIQUIDITY",
                    severity = "HIGH",
                    title = "Very thin liquidity (< \$10K)",
                    detail = "Pool reserves are \$${totalReserveUsd.roundToInt()} — high slippage risk.",
                )
            }
            totalReserveUsd < 50_000.0 -> {
                score -= 14
                flags += RiskFlag(
                    id = "LOW_LIQUIDITY",
                    severity = "MEDIUM",
                    title = "Modest liquidity (< \$50K)",
                    detail = "Pool reserves are \$${totalReserveUsd.roundToInt()} — size trades carefully.",
                )
            }
            totalReserveUsd >= 250_000.0 -> {
                positives += "Deep DEX liquidity (\$${"%,d".format(totalReserveUsd.roundToInt())})"
            }
        }

        if (!poolCreatedAtIso.isNullOrBlank()) {
            runCatching {
                val createdMs = Instant.parse(poolCreatedAtIso).toEpochMilli()
                val ageHours = (nowEpochMs - createdMs) / 3_600_000.0
                when {
                    ageHours < 6.0 -> {
                        score -= 20
                        flags += RiskFlag(
                            id = "BRAND_NEW_POOL",
                            severity = "HIGH",
                            title = "Pool launched < 6h ago",
                            detail = "Top pool is ${"%.1f".format(ageHours)}h old — elevated rug-pull risk.",
                        )
                    }
                    ageHours < 48.0 -> {
                        score -= 10
                        flags += RiskFlag(
                            id = "YOUNG_POOL",
                            severity = "MEDIUM",
                            title = "Pool under 48h old",
                            detail = "Pool age is ${ageHours.roundToInt()}h — watch liquidity retention.",
                        )
                    }
                    else -> {
                        positives += "Established pool (${(ageHours / 24.0).toInt()}d old)"
                    }
                }
            }
        }

        val totalTx = buys24h + sells24h
        if (totalTx >= 20) {
            val sellRatio = sells24h.toDouble() / totalTx.toDouble()
            if (sellRatio >= 0.72) {
                score -= 12
                flags += RiskFlag(
                    id = "SELL_PRESSURE",
                    severity = "MEDIUM",
                    title = "Heavy sell pressure (${(sellRatio * 100).roundToInt()}% sells)",
                    detail = "$sells24h sells vs $buys24h buys in 24h.",
                )
            } else {
                positives += "Active order flow ($buys24h buys / $sells24h sells)"
            }
        }

        if (totalReserveUsd > 0 && volume24hUsd in 0.01..499.99) {
            score -= 8
            flags += RiskFlag(
                id = "LOW_VOLUME",
                severity = "LOW",
                title = "Very low 24h volume",
                detail = "24h volume is \$${volume24hUsd.roundToInt()}.",
            )
        }

        val clamped = max(0, min(100, score))
        val (verdict, summary) = when {
            clamped < 40 -> RiskVerdict.DANGER to "Critical red flags detected — avoid swapping without manual verification."
            clamped < 65 -> RiskVerdict.HIGH_RISK to "Multiple risk flags in mint controls, liquidity, or whale concentration."
            clamped < 82 -> RiskVerdict.CAUTION to "Trade carefully — review highlighted liquidity or concentration signals."
            else -> RiskVerdict.SAFE to "Strong DEX liquidity and clean on-chain mint controls."
        }

        return RiskAssessment(
            score = clamped,
            verdict = verdict,
            summary = summary,
            flags = flags,
            positives = positives,
        )
    }
}
