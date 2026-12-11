package com.seekershield.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * Zero-key-in-APK network repository.
 *
 * When a user configures a self-hosted SeekerShield Proxy URL (proxy-backend/),
 * all CoinGecko requests route through the server so COINGECKO_API_KEY never touches the APK.
 * When no custom proxy URL is set, it gracefully uses keyless CoinGecko Public / GeckoTerminal
 * Solana Onchain endpoints + direct Solana RPC so judges can test immediately upon APK install.
 */
class SeekerRepository {

    companion object {
        const val SOL_MINT = "So11111111111111111111111111111111111111112"
        const val USDC_MINT = "EPjFWdd5AufqSSqeM2qN1xzybapC8G4wEGGkZwyTDt1v"
        const val JUP_MINT = "JUPyiwrYJFskUPiHa7hkeR8VUtAeFoSYbKedZNsDvCN"
        const val BONK_MINT = "DezXAZ8z7PnrnRJjz3wXBoRgixCa6xjnB7YaB1pPB263"

        private const val GECKOTERMINAL_BASE = "https://api.geckoterminal.com/api/v2"
        private const val COINGECKO_PUBLIC_BASE = "https://api.coingecko.com/api/v3"
        private const val MAINNET_RPC = "https://api.mainnet-beta.solana.com"
        private const val DEVNET_RPC = "https://api.devnet.solana.com"
        private const val TOKEN_PROGRAM = "TokenkegQfeZyiNwAJbNbGKPFXCWuBvf9Ss623VQ5DA"
        private const val TOKEN_2022_PROGRAM = "TokenzQdBNbLqP5VEhdkAS6EPFLC1PHnBqCXEpPxuEb"
        private const val SEEKER_SGT_AUTHORITY = "GT2zuHVaZQYZSyQMgJPLzvkmyztfyXg2NJunqFp4p3A4"
    }

    suspend fun auditToken(
        mint: String,
        fiatCode: String,
        cluster: String,
        proxyBaseUrl: String,
    ): TokenAuditResult = withContext(Dispatchers.IO) {
        val cleanProxy = proxyBaseUrl.trim().trimEnd('/')
        if (cleanProxy.isNotEmpty()) {
            val proxyResult = runCatching { fetchAuditFromProxy(cleanProxy, mint, fiatCode, cluster) }.getOrNull()
            if (proxyResult != null) return@withContext proxyResult
        }

        // Direct keyless fallback: CoinGecko Onchain (GeckoTerminal) + CoinGecko Simple Price + Solana RPC
        val fiatLower = fiatCode.lowercase()
        val fiatPerUsd = fetchFiatRatePerUsd(fiatLower)
        val onchainJson = httpGetJson("$GECKOTERMINAL_BASE/networks/solana/tokens/${enc(mint)}?include=top_pools")
        val dataAttrs = onchainJson.optJSONObject("data")?.optJSONObject("attributes") ?: JSONObject()
        val included = onchainJson.optJSONArray("included")
        val topPoolObj = if (included != null && included.length() > 0) included.optJSONObject(0) else null
        val poolAttrs = topPoolObj?.optJSONObject("attributes")

        val priceUsd = dataAttrs.optString("price_usd", "0").toDoubleOrNull() ?: 0.0
        val fdvUsd = dataAttrs.optString("fdv_usd", "0").toDoubleOrNull() ?: 0.0
        val totalReserveUsd = dataAttrs.optString("total_reserve_in_usd", "0").toDoubleOrNull()
            ?: poolAttrs?.optString("reserve_in_usd", "0")?.toDoubleOrNull() ?: 0.0
        val volume24hUsd = dataAttrs.optJSONObject("volume_usd")?.optString("h24", "0")?.toDoubleOrNull()
            ?: poolAttrs?.optJSONObject("volume_usd")?.optString("h24", "0")?.toDoubleOrNull() ?: 0.0
        val priceChange24h = poolAttrs?.optJSONObject("price_change_percentage")?.optString("h24", "0")?.toDoubleOrNull() ?: 0.0
        val tx24 = poolAttrs?.optJSONObject("transactions")?.optJSONObject("h24")
        val buys24h = tx24?.optInt("buys", 0) ?: 0
        val sells24h = tx24?.optInt("sells", 0) ?: 0
        val poolCreatedAt = poolAttrs?.optString("pool_created_at", "")?.takeIf { it.isNotBlank() }
        val topPoolName = poolAttrs?.optString("name", "")?.takeIf { it.isNotBlank() }
        val topPoolDex = topPoolObj?.optJSONObject("relationships")?.optJSONObject("dex")
            ?.optJSONObject("data")?.optString("id", "solana-dex")

        val mintSecurity = runCatching { fetchSolanaMintSecurity(mint, cluster) }.getOrNull()
        val risk = RiskEngine.compute(
            totalReserveUsd = totalReserveUsd,
            volume24hUsd = volume24hUsd,
            poolCreatedAtIso = poolCreatedAt,
            buys24h = buys24h,
            sells24h = sells24h,
            mintSecurity = mintSecurity,
        )

        TokenAuditResult(
            mint = mint,
            name = dataAttrs.optString("name", "Unknown Token"),
            symbol = dataAttrs.optString("symbol", "???"),
            priceUsd = priceUsd,
            priceFiat = priceUsd * fiatPerUsd,
            fiatCode = fiatCode.uppercase(),
            fdvUsd = fdvUsd,
            totalReserveUsd = totalReserveUsd,
            volume24hUsd = volume24hUsd,
            priceChange24h = priceChange24h,
            topPoolName = topPoolName,
            topPoolDex = topPoolDex,
            poolCreatedAt = poolCreatedAt,
            buys24h = buys24h,
            sells24h = sells24h,
            mintSecurity = mintSecurity,
            risk = risk,
        )
    }

    suspend fun fetchTrendingPools(proxyBaseUrl: String): List<TrendingPool> = withContext(Dispatchers.IO) {
        val cleanProxy = proxyBaseUrl.trim().trimEnd('/')
        if (cleanProxy.isNotEmpty()) {
            val fromProxy = runCatching {
                val json = httpGetJson("$cleanProxy/api/v1/trending?limit=10")
                val arr = json.optJSONArray("pools") ?: JSONArray()
                buildList {
                    for (i in 0 until arr.length()) {
                        val o = arr.getJSONObject(i)
                        add(
                            TrendingPool(
                                mint = o.optString("mint"),
                                name = o.optString("name"),
                                dexId = o.optString("dexId", "solana-dex"),
                                priceUsd = o.optDouble("priceUsd", 0.0),
                                reserveUsd = o.optDouble("reserveUsd", 0.0),
                                volume24hUsd = o.optDouble("volume24hUsd", 0.0),
                                priceChange24h = o.optDouble("priceChange24h", 0.0),
                                buys24h = o.optInt("buys24h", 0),
                                sells24h = o.optInt("sells24h", 0),
                            )
                        )
                    }
                }
            }.getOrNull()
            if (!fromProxy.isNullOrEmpty()) return@withContext fromProxy
        }

        val raw = httpGetJson("$GECKOTERMINAL_BASE/networks/solana/trending_pools?page=1")
        val arr = raw.optJSONArray("data") ?: JSONArray()
        buildList {
            for (i in 0 until minOf(arr.length(), 10)) {
                val item = arr.getJSONObject(i)
                val attrs = item.optJSONObject("attributes") ?: continue
                val baseId = item.optJSONObject("relationships")
                    ?.optJSONObject("base_token")
                    ?.optJSONObject("data")
                    ?.optString("id", "") ?: ""
                val mint = baseId.removePrefix("solana_")
                if (mint.isBlank()) continue
                val tx = attrs.optJSONObject("transactions")?.optJSONObject("h24")
                add(
                    TrendingPool(
                        mint = mint,
                        name = attrs.optString("name", "SOL Pool"),
                        dexId = item.optJSONObject("relationships")?.optJSONObject("dex")
                            ?.optJSONObject("data")?.optString("id", "solana-dex") ?: "solana-dex",
                        priceUsd = attrs.optString("base_token_price_usd", "0").toDoubleOrNull() ?: 0.0,
                        reserveUsd = attrs.optString("reserve_in_usd", "0").toDoubleOrNull() ?: 0.0,
                        volume24hUsd = attrs.optJSONObject("volume_usd")?.optString("h24", "0")?.toDoubleOrNull() ?: 0.0,
                        priceChange24h = attrs.optJSONObject("price_change_percentage")?.optString("h24", "0")?.toDoubleOrNull() ?: 0.0,
                        buys24h = tx?.optInt("buys", 0) ?: 0,
                        sells24h = tx?.optInt("sells", 0) ?: 0,
                    )
                )
            }
        }
    }

    suspend fun quoteFiatPayment(
        fiatCode: String,
        fiatAmount: Double,
        mint: String,
        recipient: String,
        merchantLabel: String,
        proxyBaseUrl: String,
    ): FiatPayQuote = withContext(Dispatchers.IO) {
        val fiatLower = fiatCode.lowercase()
        val fiatPerUsd = fetchFiatRatePerUsd(fiatLower)
        val amountUsd = if (fiatLower == "usd") fiatAmount else fiatAmount / fiatPerUsd

        val (symbol, tokenPriceUsd, liquidityUsd) = if (mint == SOL_MINT) {
            val solPrice = fetchSolPriceUsdAndChange().first
            Triple("SOL", solPrice, 500_000_000.0)
        } else {
            val tok = auditToken(mint, fiatCode, "mainnet-beta", proxyBaseUrl)
            Triple(tok.symbol, tok.priceUsd, tok.totalReserveUsd)
        }

        require(tokenPriceUsd > 0.0) { "CoinGecko price unavailable for token." }
        val tokenAmount = amountUsd / tokenPriceUsd
        val sufficient = liquidityUsd >= maxOf(25_000.0, amountUsd * 15.0)
        val impactPct = if (liquidityUsd > 0.0) minOf(99.0, (amountUsd / liquidityUsd) * 100.0) else 100.0

        val safeRecipient = recipient.ifBlank { "Ho5vmods3ZvjAegHJ8mZTnDa1zbp2Rw4HDNy8Ni2bjfU" }
        val amountStr = "%.6f".format(tokenAmount)
        val labelEnc = enc(merchantLabel.ifBlank { "SeekerShield Tap-to-Pay" })
        val msgEnc = enc("${"%.2f".format(fiatAmount)} ${fiatCode.uppercase()} via CoinGecko")
        val uri = if (mint == SOL_MINT) {
            "solana:$safeRecipient?amount=$amountStr&label=$labelEnc&message=$msgEnc"
        } else {
            "solana:$safeRecipient?amount=$amountStr&spl-token=$mint&label=$labelEnc&message=$msgEnc"
        }

        FiatPayQuote(
            fiatCode = fiatCode.uppercase(),
            fiatAmount = fiatAmount,
            amountUsd = amountUsd,
            mint = mint,
            symbol = symbol,
            tokenPriceUsd = tokenPriceUsd,
            tokenAmount = tokenAmount,
            liquidityUsd = liquidityUsd,
            liquiditySufficient = sufficient,
            estimatedImpactPct = impactPct,
            solanaPayUri = uri,
        )
    }

    suspend fun fetchWalletSummary(
        address: String,
        cluster: String,
        fiatCode: String,
    ): WalletSummary = withContext(Dispatchers.IO) {
        val rpcUrl = if (cluster == "devnet") DEVNET_RPC else MAINNET_RPC
        val balJson = rpcPost(rpcUrl, "getBalance", JSONArray().put(address))
        val lamports = balJson.optJSONObject("result")?.optLong("value", 0L) ?: 0L
        val solBalance = lamports / 1_000_000_000.0

        val splJson = runCatching {
            rpcPost(
                rpcUrl,
                "getTokenAccountsByOwner",
                JSONArray()
                    .put(address)
                    .put(JSONObject().put("programId", TOKEN_PROGRAM))
                    .put(JSONObject().put("encoding", "jsonParsed")),
            )
        }.getOrNull()

        val token22Json = runCatching {
            rpcPost(
                rpcUrl,
                "getTokenAccountsByOwner",
                JSONArray()
                    .put(address)
                    .put(JSONObject().put("programId", TOKEN_2022_PROGRAM))
                    .put(JSONObject().put("encoding", "jsonParsed")),
            )
        }.getOrNull()

        var splCount = 0
        var hasSgt = false

        fun scanAccounts(arr: JSONArray?, isToken22: Boolean) {
            if (arr == null) return
            for (i in 0 until arr.length()) {
                val info = arr.optJSONObject(i)
                    ?.optJSONObject("account")
                    ?.optJSONObject("data")
                    ?.optJSONObject("parsed")
                    ?.optJSONObject("info") ?: continue
                val uiAmt = info.optJSONObject("tokenAmount")?.optDouble("uiAmount", 0.0) ?: 0.0
                if (uiAmt > 0.0) {
                    splCount++
                    if (isToken22) {
                        val rawStr = info.toString()
                        if (rawStr.contains(SEEKER_SGT_AUTHORITY) || rawStr.contains("seeker", ignoreCase = true)) {
                            hasSgt = true
                        }
                    }
                }
            }
        }

        scanAccounts(splJson?.optJSONObject("result")?.optJSONArray("value"), false)
        scanAccounts(token22Json?.optJSONObject("result")?.optJSONArray("value"), true)

        val (solPriceUsd, solChange24h) = fetchSolPriceUsdAndChange()
        val fiatPerUsd = fetchFiatRatePerUsd(fiatCode.lowercase())
        val totalUsd = solBalance * solPriceUsd

        WalletSummary(
            address = address,
            cluster = cluster,
            solBalance = solBalance,
            solPriceUsd = solPriceUsd,
            solChange24h = solChange24h,
            totalUsd = totalUsd,
            totalFiat = totalUsd * fiatPerUsd,
            fiatCode = fiatCode.uppercase(),
            splTokenCount = splCount,
            hasSeekerGenesisToken = hasSgt,
        )
    }

    suspend fun fetchTokenPriceUsd(mint: String): Double = withContext(Dispatchers.IO) {
        if (mint == SOL_MINT) return@withContext fetchSolPriceUsdAndChange().first
        val json = httpGetJson("$GECKOTERMINAL_BASE/simple/networks/solana/token_price/${enc(mint)}")
        val prices = json.optJSONObject("data")?.optJSONObject("attributes")?.optJSONObject("token_prices")
        prices?.optString(mint, "0")?.toDoubleOrNull() ?: 0.0
    }

    suspend fun fetchSolPriceUsdAndChange(): Pair<Double, Double> = withContext(Dispatchers.IO) {
        val json = httpGetJson("$COINGECKO_PUBLIC_BASE/simple/price?ids=solana&vs_currencies=usd&include_24hr_change=true")
        val sol = json.optJSONObject("solana")
        val price = sol?.optDouble("usd", 0.0) ?: 0.0
        val change = sol?.optDouble("usd_24h_change", 0.0) ?: 0.0
        price to change
    }

    private fun fetchFiatRatePerUsd(fiatLower: String): Double {
        if (fiatLower == "usd") return 1.0
        return runCatching {
            val json = httpGetJson("$COINGECKO_PUBLIC_BASE/simple/price?ids=usd-coin&vs_currencies=${enc(fiatLower)}")
            json.optJSONObject("usd-coin")?.optDouble(fiatLower, 1.0)?.takeIf { it > 0.0 } ?: 1.0
        }.getOrDefault(1.0)
    }

    private fun fetchSolanaMintSecurity(mint: String, cluster: String): MintSecurityInfo? {
        val rpcUrl = if (cluster == "devnet") DEVNET_RPC else MAINNET_RPC
        val acc = rpcPost(
            rpcUrl,
            "getAccountInfo",
            JSONArray().put(mint).put(JSONObject().put("encoding", "jsonParsed")),
        )
        val value = acc.optJSONObject("result")?.optJSONObject("value") ?: return null
        val owner = value.optString("owner", TOKEN_PROGRAM)
        val info = value.optJSONObject("data")?.optJSONObject("parsed")?.optJSONObject("info") ?: return null
        val supply = info.optString("supply", "0")
        val supplyNum = supply.toDoubleOrNull() ?: 0.0
        val mintAuth = if (info.isNull("mintAuthority")) null else info.optString("mintAuthority").takeIf { it.isNotBlank() }
        val freezeAuth = if (info.isNull("freezeAuthority")) null else info.optString("freezeAuthority").takeIf { it.isNotBlank() }

        var top1Pct: Double? = null
        var top10Pct: Double? = null
        if (supplyNum > 0.0) {
            runCatching {
                val largest = rpcPost(rpcUrl, "getTokenLargestAccounts", JSONArray().put(mint))
                val arr = largest.optJSONObject("result")?.optJSONArray("value")
                if (arr != null && arr.length() > 0) {
                    val top1Amt = arr.getJSONObject(0).optString("amount", "0").toDoubleOrNull() ?: 0.0
                    var top10Amt = 0.0
                    for (i in 0 until minOf(arr.length(), 10)) {
                        top10Amt += arr.getJSONObject(i).optString("amount", "0").toDoubleOrNull() ?: 0.0
                    }
                    top1Pct = (top1Amt / supplyNum) * 100.0
                    top10Pct = (top10Amt / supplyNum) * 100.0
                }
            }
        }

        return MintSecurityInfo(
            program = if (owner == TOKEN_2022_PROGRAM) "Token-2022" else "SPL Token",
            decimals = info.optInt("decimals", 0),
            supply = supply,
            mintAuthority = mintAuth,
            freezeAuthority = freezeAuth,
            top1HolderPct = top1Pct,
            top10HolderPct = top10Pct,
        )
    }

    private fun fetchAuditFromProxy(
        proxyBase: String,
        mint: String,
        fiatCode: String,
        cluster: String,
    ): TokenAuditResult {
        val json = httpGetJson("$proxyBase/api/v1/token/${enc(mint)}/audit?cluster=${enc(cluster)}")
        val tok = json.getJSONObject("token")
        val topPool = json.optJSONObject("topPool")
        val mintInfo = json.optJSONObject("mintInfo")
        val hc = json.optJSONObject("holderConcentration")
        val riskJson = json.getJSONObject("risk")
        val fiatPerUsd = fetchFiatRatePerUsd(fiatCode.lowercase())
        val priceUsd = tok.optDouble("priceUsd", 0.0)

        val flags = buildList {
            val arr = riskJson.optJSONArray("flags") ?: JSONArray()
            for (i in 0 until arr.length()) {
                val f = arr.getJSONObject(i)
                add(RiskFlag(f.optString("id"), f.optString("severity"), f.optString("title"), f.optString("detail")))
            }
        }
        val positives = buildList {
            val arr = riskJson.optJSONArray("positives") ?: JSONArray()
            for (i in 0 until arr.length()) add(arr.optString(i))
        }

        return TokenAuditResult(
            mint = mint,
            name = tok.optString("name", "Unknown"),
            symbol = tok.optString("symbol", "???"),
            priceUsd = priceUsd,
            priceFiat = priceUsd * fiatPerUsd,
            fiatCode = fiatCode.uppercase(),
            fdvUsd = tok.optDouble("fdvUsd", 0.0),
            totalReserveUsd = tok.optDouble("totalReserveUsd", 0.0),
            volume24hUsd = tok.optDouble("volume24hUsd", 0.0),
            priceChange24h = tok.optDouble("priceChange24h", 0.0),
            topPoolName = topPool?.optString("name")?.takeIf { it.isNotBlank() },
            topPoolDex = topPool?.optString("dexId")?.takeIf { it.isNotBlank() },
            poolCreatedAt = topPool?.optString("poolCreatedAt")?.takeIf { it.isNotBlank() },
            buys24h = topPool?.optInt("buys24h", 0) ?: 0,
            sells24h = topPool?.optInt("sells24h", 0) ?: 0,
            mintSecurity = mintInfo?.let {
                MintSecurityInfo(
                    program = it.optString("program", "SPL Token"),
                    decimals = it.optInt("decimals", 0),
                    supply = it.optString("supply", "0"),
                    mintAuthority = if (it.isNull("mintAuthority")) null else it.optString("mintAuthority"),
                    freezeAuthority = if (it.isNull("freezeAuthority")) null else it.optString("freezeAuthority"),
                    top1HolderPct = hc?.optDouble("top1Pct"),
                    top10HolderPct = hc?.optDouble("top10Pct"),
                )
            },
            risk = RiskAssessment(
                score = riskJson.optInt("score", 50),
                verdict = runCatching { RiskVerdict.valueOf(riskJson.optString("verdict", "CAUTION")) }
                    .getOrDefault(RiskVerdict.CAUTION),
                summary = riskJson.optString("summary", ""),
                flags = flags,
                positives = positives,
            ),
        )
    }

    private fun httpGetJson(urlStr: String): JSONObject {
        val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 10_000
            readTimeout = 10_000
            setRequestProperty("Accept", "application/json")
            setRequestProperty("User-Agent", "SeekerShield-Android/1.0")
        }
        return try {
            val stream = if (conn.responseCode in 200..299) conn.inputStream else conn.errorStream
            val text = BufferedReader(InputStreamReader(stream)).use { it.readText() }
            if (conn.responseCode !in 200..299) {
                throw IllegalStateException("HTTP ${conn.responseCode}: ${text.take(140)}")
            }
            JSONObject(text)
        } finally {
            conn.disconnect()
        }
    }

    private fun rpcPost(rpcUrl: String, method: String, params: JSONArray): JSONObject {
        val conn = (URL(rpcUrl).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            doOutput = true
            connectTimeout = 10_000
            readTimeout = 10_000
            setRequestProperty("Content-Type", "application/json")
        }
        val payload = JSONObject()
            .put("jsonrpc", "2.0")
            .put("id", 1)
            .put("method", method)
            .put("params", params)
            .toString()

        return try {
            conn.outputStream.use { it.write(payload.toByteArray(Charsets.UTF_8)) }
            val text = BufferedReader(InputStreamReader(conn.inputStream)).use { it.readText() }
            JSONObject(text)
        } finally {
            conn.disconnect()
        }
    }

    private fun enc(value: String): String = URLEncoder.encode(value, "UTF-8")
}
