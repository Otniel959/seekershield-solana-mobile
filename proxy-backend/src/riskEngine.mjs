/**
 * Deterministic Pre-Swap Token Risk & Liquidity Scoring Engine.
 * Combines CoinGecko Onchain pool/market signals with Solana RPC mint & holder telemetry.
 */

export function computeRiskAssessment({ token, topPool, mintInfo, holderConcentration }) {
  let score = 100;
  const flags = [];
  const positives = [];

  // 1. On-chain Mint Authority
  if (mintInfo?.mintAuthority) {
    score -= 30;
    flags.push({
      id: "MINT_AUTHORITY_ACTIVE",
      severity: "HIGH",
      title: "Mint authority is still active",
      detail: `Authority ${mintInfo.mintAuthority.slice(0, 6)}...${mintInfo.mintAuthority.slice(-4)} can mint unlimited new tokens.`,
    });
  } else if (mintInfo) {
    positives.push("Mint authority revoked (fixed supply)");
  }

  // 2. On-chain Freeze Authority
  if (mintInfo?.freezeAuthority) {
    score -= 22;
    flags.push({
      id: "FREEZE_AUTHORITY_ACTIVE",
      severity: "HIGH",
      title: "Freeze authority is active",
      detail: "Token issuer can freeze wallet token accounts and block transfers.",
    });
  } else if (mintInfo) {
    positives.push("Freeze authority revoked");
  }

  // 3. Liquidity Depth (CoinGecko Onchain total reserve USD)
  const liquidityUsd = Number(token?.totalReserveUsd ?? topPool?.reserveUsd ?? 0);
  if (liquidityUsd <= 0) {
    score -= 35;
    flags.push({
      id: "NO_LIQUIDITY",
      severity: "CRITICAL",
      title: "No active DEX liquidity found",
      detail: "CoinGecko reports no measurable liquidity across Solana DEX pools.",
    });
  } else if (liquidityUsd < 10_000) {
    score -= 28;
    flags.push({
      id: "VERY_THIN_LIQUIDITY",
      severity: "HIGH",
      title: "Extremely thin liquidity (< $10K)",
      detail: `Only $${Math.round(liquidityUsd).toLocaleString()} in pool reserves — severe slippage and exit risk.`,
    });
  } else if (liquidityUsd < 50_000) {
    score -= 14;
    flags.push({
      id: "LOW_LIQUIDITY",
      severity: "MEDIUM",
      title: "Low liquidity (< $50K)",
      detail: `Pool reserves are $${Math.round(liquidityUsd).toLocaleString()}. Large swaps will move price sharply.`,
    });
  } else if (liquidityUsd >= 250_000) {
    positives.push(`Deep DEX liquidity ($${Math.round(liquidityUsd).toLocaleString()})`);
  }

  // 4. Pool Age
  if (topPool?.poolCreatedAt) {
    const ageHours = (Date.now() - Date.parse(topPool.poolCreatedAt)) / 3_600_000;
    if (Number.isFinite(ageHours)) {
      if (ageHours < 6) {
        score -= 20;
        flags.push({
          id: "BRAND_NEW_POOL",
          severity: "HIGH",
          title: "Pool launched less than 6 hours ago",
          detail: `Top pool age is ${ageHours.toFixed(1)}h. Early pools carry elevated rug-pull risk.`,
        });
      } else if (ageHours < 48) {
        score -= 10;
        flags.push({
          id: "YOUNG_POOL",
          severity: "MEDIUM",
          title: "Pool is less than 48 hours old",
          detail: `Top pool age is ${Math.round(ageHours)}h — monitor liquidity retention.`,
        });
      } else {
        const ageDays = Math.floor(ageHours / 24);
        positives.push(`Established pool (${ageDays}d old)`);
      }
    }
  }

  // 5. Holder Concentration (Top 10 accounts via Solana RPC getTokenLargestAccounts)
  if (holderConcentration && Number.isFinite(holderConcentration.top10Pct)) {
    const top10 = holderConcentration.top10Pct;
    const top1 = holderConcentration.top1Pct ?? 0;
    if (top1 >= 45) {
      score -= 25;
      flags.push({
        id: "SINGLE_WHALE_DOMINANCE",
        severity: "HIGH",
        title: `Single holder controls ${top1.toFixed(1)}% of supply`,
        detail: "Extreme concentration in one account (verify if LP vault or burn address).",
      });
    } else if (top10 >= 65) {
      score -= 15;
      flags.push({
        id: "HIGH_TOP10_CONCENTRATION",
        severity: "MEDIUM",
        title: `Top 10 accounts hold ${top10.toFixed(1)}% of supply`,
        detail: "High holder concentration increases sudden dump risk.",
      });
    } else {
      positives.push(`Healthy holder spread (top 10 hold ${top10.toFixed(1)}%)`);
    }
  }

  // 6. 24h Buy vs Sell Pressure (CoinGecko Onchain transactions)
  const buys = Number(topPool?.buys24h ?? 0);
  const sells = Number(topPool?.sells24h ?? 0);
  const totalTx = buys + sells;
  if (totalTx >= 20) {
    const sellRatio = sells / totalTx;
    if (sellRatio >= 0.72) {
      score -= 12;
      flags.push({
        id: "HEAVY_SELL_PRESSURE",
        severity: "MEDIUM",
        title: `Heavy sell pressure (${Math.round(sellRatio * 100)}% sells)`,
        detail: `${sells.toLocaleString()} sells vs ${buys.toLocaleString()} buys in the last 24h.`,
      });
    } else if (sellRatio <= 0.55) {
      positives.push(`Balanced/bullish order flow (${buys.toLocaleString()} buys / ${sells.toLocaleString()} sells)`);
    }
  }

  // 7. Volume to Liquidity sanity check
  const vol24h = Number(token?.volume24hUsd ?? topPool?.volume24hUsd ?? 0);
  if (liquidityUsd > 0 && vol24h > 0 && vol24h < 500) {
    score -= 8;
    flags.push({
      id: "ILLIQUID_ACTIVITY",
      severity: "LOW",
      title: "Very low 24h trading volume",
      detail: `24h volume is $${Math.round(vol24h).toLocaleString()}.`,
    });
  }

  score = Math.max(0, Math.min(100, Math.round(score)));

  let verdict = "SAFE";
  let summary = "Strong liquidity and clean on-chain mint controls.";
  if (score < 40) {
    verdict = "DANGER";
    summary = "Critical red flags detected — avoid swapping without deep manual verification.";
  } else if (score < 65) {
    verdict = "HIGH_RISK";
    summary = "Multiple risk factors detected in mint permissions, liquidity, or concentration.";
  } else if (score < 82) {
    verdict = "CAUTION";
    summary = "Trade with caution — review highlighted liquidity or concentration notes.";
  }

  return {
    score,
    verdict,
    summary,
    flags,
    positives,
  };
}
