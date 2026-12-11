package com.seekershield.data

import java.net.URLDecoder

object SolanaPayParser {
    private val BASE58_REGEX = Regex("\\b[1-9A-HJ-NP-Za-km-z]{32,44}\\b")

    fun parse(rawInput: String): ParsedSolanaInput {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) return ParsedSolanaInput()

        if (trimmed.startsWith("solana:", ignoreCase = true)) {
            val withoutScheme = trimmed.substringAfter(":")
            val recipient = withoutScheme.substringBefore("?").trim().takeIf { BASE58_REGEX.matches(it) }
            val query = withoutScheme.substringAfter("?", "")
            val params = parseQuery(query)
            val mint = params["spl-token"]?.takeIf { BASE58_REGEX.matches(it) }
                ?: "So11111111111111111111111111111111111111112"
            val amount = params["amount"]?.toDoubleOrNull()
            val label = params["label"]

            return ParsedSolanaInput(
                mint = mint,
                recipient = recipient,
                amount = amount,
                label = label,
                isSolanaPayUri = true,
            )
        }

        // Extract first valid Base58 Solana public key / mint from pasted or shared text
        val match = BASE58_REGEX.find(trimmed)?.value
        return ParsedSolanaInput(mint = match, isSolanaPayUri = false)
    }

    private fun parseQuery(query: String): Map<String, String> {
        if (query.isBlank()) return emptyMap()
        return query.split("&").mapNotNull { pair ->
            val idx = pair.indexOf('=')
            if (idx <= 0) null
            else {
                val key = URLDecoder.decode(pair.substring(0, idx), "UTF-8")
                val value = URLDecoder.decode(pair.substring(idx + 1), "UTF-8")
                key to value
            }
        }.toMap()
    }
}
