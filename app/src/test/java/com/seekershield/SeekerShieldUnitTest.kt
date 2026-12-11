package com.seekershield

import com.seekershield.data.MintSecurityInfo
import com.seekershield.data.RiskEngine
import com.seekershield.data.RiskVerdict
import com.seekershield.data.SolanaPayParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SeekerShieldUnitTest {

    @Test
    fun safeTokenScoresHighAndSafe() {
        val result = RiskEngine.compute(
            totalReserveUsd = 3_100_000.0,
            volume24hUsd = 2_600_000.0,
            poolCreatedAtIso = "2024-03-19T00:00:00Z",
            buys24h = 400,
            sells24h = 420,
            mintSecurity = MintSecurityInfo(
                program = "SPL Token",
                decimals = 6,
                supply = "1000000000",
                mintAuthority = null,
                freezeAuthority = null,
                top1HolderPct = 10.5,
                top10HolderPct = 35.0,
            ),
        )
        assertEquals(RiskVerdict.SAFE, result.verdict)
        assertTrue(result.score >= 85)
        assertTrue(result.flags.isEmpty())
    }

    @Test
    fun rugRiskTokenScoresDanger() {
        val result = RiskEngine.compute(
            totalReserveUsd = 3_500.0,
            volume24hUsd = 250.0,
            poolCreatedAtIso = "2026-12-11T03:00:00Z",
            buys24h = 8,
            sells24h = 42,
            mintSecurity = MintSecurityInfo(
                program = "SPL Token",
                decimals = 9,
                supply = "1000000000",
                mintAuthority = "7jHGjfwer6d7eMjvPuHJdxpRxsQk7TDZ7BxVyHEFpump",
                freezeAuthority = "7jHGjfwer6d7eMjvPuHJdxpRxsQk7TDZ7BxVyHEFpump",
                top1HolderPct = 58.0,
                top10HolderPct = 85.0,
            ),
            nowEpochMs = 1_796_965_200_000L, // 2026-12-11T05:00:00Z
        )
        assertEquals(RiskVerdict.DANGER, result.verdict)
        assertTrue(result.score < 40)
        assertTrue(result.flags.any { it.id == "MINT_AUTHORITY_ACTIVE" })
        assertTrue(result.flags.any { it.id == "FREEZE_AUTHORITY_ACTIVE" })
    }

    @Test
    fun parsesSolanaPayUriWithSplToken() {
        val uri = "solana:Ho5vmods3ZvjAegHJ8mZTnDa1zbp2Rw4HDNy8Ni2bjfU?amount=128.3&spl-token=JUPyiwrYJFskUPiHa7hkeR8VUtAeFoSYbKedZNsDvCN&label=Cafe%20Sol"
        val parsed = SolanaPayParser.parse(uri)
        assertTrue(parsed.isSolanaPayUri)
        assertEquals("Ho5vmods3ZvjAegHJ8mZTnDa1zbp2Rw4HDNy8Ni2bjfU", parsed.recipient)
        assertEquals("JUPyiwrYJFskUPiHa7hkeR8VUtAeFoSYbKedZNsDvCN", parsed.mint)
        assertEquals("Cafe Sol", parsed.label)
        assertEquals(128.3, parsed.amount ?: 0.0, 0.001)
    }

    @Test
    fun extractsMintFromTelegramShareText() {
        val text = "Check out this Solana token: JUPyiwrYJFskUPiHa7hkeR8VUtAeFoSYbKedZNsDvCN before buying!"
        val parsed = SolanaPayParser.parse(text)
        assertEquals("JUPyiwrYJFskUPiHa7hkeR8VUtAeFoSYbKedZNsDvCN", parsed.mint)
    }
}
