import http from "node:http";
import { URL } from "node:url";
import {
  getApiTier,
  getFiatRates,
  getMultiTokenPricesUsd,
  getSolanaTokenOnchain,
  getTrendingSolanaPools,
} from "./coingecko.mjs";
import { computeRiskAssessment } from "./riskEngine.mjs";
import { getHolderConcentration, getMintSecurityInfo, getWalletOnchainState } from "./solanaRpc.mjs";

const SOL_MINT = "So11111111111111111111111111111111111111112";
const BASE58_RE = /^[1-9A-HJ-NP-Za-km-z]{32,44}$/;

function sendJson(res, status, data) {
  const body = JSON.stringify(data);
  res.writeHead(status, {
    "content-type": "application/json; charset=utf-8",
    "access-control-allow-origin": "*",
    "access-control-allow-methods": "GET,OPTIONS",
    "access-control-allow-headers": "content-type",
    "cache-control": "public, max-age=15",
  });
  res.end(body);
}

export async function handleRequest(req, res) {
  if (req.method === "OPTIONS") {
    res.writeHead(204, {
      "access-control-allow-origin": "*",
      "access-control-allow-methods": "GET,OPTIONS",
      "access-control-allow-headers": "content-type",
    });
    res.end();
    return;
  }

  const url = new URL(req.url, `http://${req.headers.host || "localhost"}`);
  const path = url.pathname;

  try {
    if (path === "/health" || path === "/") {
      return sendJson(res, 200, {
        service: "seekershield-proxy",
        status: "ok",
        coingeckoTier: getApiTier(),
        attribution: "Powered by CoinGecko API",
        timestamp: new Date().toISOString(),
      });
    }

    if (path === "/api/v1/trending") {
      const limit = Math.min(25, Math.max(1, Number(url.searchParams.get("limit") || 15)));
      const data = await getTrendingSolanaPools(limit);
      return sendJson(res, 200, data);
    }

    if (path === "/api/v1/fiat-quote") {
      const fiat = (url.searchParams.get("fiat") || "usd").toLowerCase();
      const amount = Number(url.searchParams.get("amount") || 0);
      const mint = url.searchParams.get("mint") || SOL_MINT;
      const recipient = url.searchParams.get("recipient") || "";

      if (!Number.isFinite(amount) || amount <= 0) {
        return sendJson(res, 400, { error: "Query parameter 'amount' must be a positive number." });
      }
      if (!BASE58_RE.test(mint)) {
        return sendJson(res, 400, { error: "Invalid Solana token mint address." });
      }

      const [fiatData, tokenData] = await Promise.all([
        getFiatRates(`usd,${fiat}`),
        mint === SOL_MINT ? Promise.resolve(null) : getSolanaTokenOnchain(mint),
      ]);

      const usdcFiatRate = Number(fiatData.prices?.["usd-coin"]?.[fiat] ?? 1);
      const solUsd = Number(fiatData.prices?.solana?.usd ?? 0);
      const amountUsd = fiat === "usd" ? amount : amount / usdcFiatRate;

      const tokenPriceUsd = mint === SOL_MINT ? solUsd : Number(tokenData?.token?.priceUsd ?? 0);
      const symbol = mint === SOL_MINT ? "SOL" : tokenData?.token?.symbol ?? "TOKEN";
      const liquidityUsd = mint === SOL_MINT ? 500_000_000 : Number(tokenData?.token?.totalReserveUsd ?? 0);

      if (tokenPriceUsd <= 0) {
        return sendJson(res, 422, { error: "Unable to price token via CoinGecko API." });
      }

      const tokenAmount = amountUsd / tokenPriceUsd;
      const liquiditySufficient = liquidityUsd >= Math.max(25_000, amountUsd * 15);
      const estimatedImpactPct = liquidityUsd > 0 ? Math.min(99, (amountUsd / liquidityUsd) * 100) : 100;

      const solanaPayUri = recipient && BASE58_RE.test(recipient)
        ? mint === SOL_MINT
          ? `solana:${recipient}?amount=${tokenAmount.toFixed(6)}&label=SeekerShield%20Tap-to-Pay&message=${encodeURIComponent(`${amount} ${fiat.toUpperCase()} via CoinGecko`)}`
          : `solana:${recipient}?amount=${tokenAmount.toFixed(6)}&spl-token=${mint}&label=SeekerShield%20Tap-to-Pay&message=${encodeURIComponent(`${amount} ${fiat.toUpperCase()} via CoinGecko`)}`
        : null;

      return sendJson(res, 200, {
        fiat: fiat.toUpperCase(),
        fiatAmount: amount,
        amountUsd: Number(amountUsd.toFixed(4)),
        fiatPerUsd: usdcFiatRate,
        mint,
        symbol,
        tokenPriceUsd,
        tokenAmount: Number(tokenAmount.toFixed(6)),
        liquidityUsd,
        liquiditySufficient,
        estimatedImpactPct: Number(estimatedImpactPct.toFixed(4)),
        solanaPayUri,
        attribution: fiatData.attribution,
        quotedAt: new Date().toISOString(),
      });
    }

    const auditMatch = path.match(/^\/api\/v1\/token\/([1-9A-HJ-NP-Za-km-z]{32,44})\/audit$/);
    if (auditMatch) {
      const mint = auditMatch[1];
      const cluster = url.searchParams.get("cluster") === "devnet" ? "devnet" : "mainnet-beta";

      const [onchain, mintInfo] = await Promise.all([
        getSolanaTokenOnchain(mint),
        getMintSecurityInfo(mint, cluster).catch(() => null),
      ]);

      const holderConcentration = mintInfo
        ? await getHolderConcentration(mint, mintInfo.supply, cluster).catch(() => null)
        : null;

      const risk = computeRiskAssessment({
        token: onchain.token,
        topPool: onchain.topPool,
        mintInfo,
        holderConcentration,
      });

      return sendJson(res, 200, {
        mint,
        cluster,
        token: onchain.token,
        topPool: onchain.topPool,
        mintInfo,
        holderConcentration,
        risk,
        attribution: onchain.attribution,
        auditedAt: new Date().toISOString(),
      });
    }

    const walletMatch = path.match(/^\/api\/v1\/wallet\/([1-9A-HJ-NP-Za-km-z]{32,44})\/summary$/);
    if (walletMatch) {
      const address = walletMatch[1];
      const cluster = url.searchParams.get("cluster") === "devnet" ? "devnet" : "mainnet-beta";
      const fiat = (url.searchParams.get("fiat") || "usd").toLowerCase();

      const [walletState, fiatRates] = await Promise.all([
        getWalletOnchainState(address, cluster),
        getFiatRates(`usd,${fiat}`),
      ]);

      const mints = walletState.holdings.map((h) => h.mint);
      const tokenPrices = await getMultiTokenPricesUsd(mints).catch(() => ({}));

      const solPriceUsd = Number(fiatRates.prices?.solana?.usd ?? 0);
      const solChange24h = Number(fiatRates.prices?.solana?.usd_24h_change ?? 0);
      const fiatPerUsd = fiat === "usd" ? 1 : Number(fiatRates.prices?.["usd-coin"]?.[fiat] ?? 1);

      const solValueUsd = walletState.solBalance * solPriceUsd;
      const pricedHoldings = walletState.holdings
        .map((h) => {
          const priceUsd = Number(tokenPrices[h.mint] ?? 0);
          return {
            ...h,
            priceUsd,
            valueUsd: h.uiAmount * priceUsd,
          };
        })
        .sort((a, b) => b.valueUsd - a.valueUsd);

      const totalUsd = solValueUsd + pricedHoldings.reduce((acc, h) => acc + h.valueUsd, 0);

      return sendJson(res, 200, {
        walletAddress: address,
        cluster,
        fiat: fiat.toUpperCase(),
        fiatPerUsd,
        solBalance: walletState.solBalance,
        solPriceUsd,
        solChange24h,
        solValueUsd: Number(solValueUsd.toFixed(2)),
        totalUsd: Number(totalUsd.toFixed(2)),
        totalFiat: Number((totalUsd * fiatPerUsd).toFixed(2)),
        tokenCount: pricedHoldings.length,
        holdings: pricedHoldings.slice(0, 20),
        hasSeekerGenesisToken: walletState.hasSeekerGenesisToken,
        attribution: fiatRates.attribution,
        updatedAt: new Date().toISOString(),
      });
    }

    return sendJson(res, 404, { error: "Not found", path });
  } catch (err) {
    return sendJson(res, 502, {
      error: "Upstream data error",
      detail: err instanceof Error ? err.message : String(err),
    });
  }
}

const isMain = process.argv[1] && new URL(import.meta.url).pathname === process.argv[1];
if (isMain) {
  const port = Number(process.env.PORT || 8787);
  const host = process.env.HOST || "0.0.0.0";
  const server = http.createServer(handleRequest);
  server.listen(port, host, () => {
    console.log(`SeekerShield CoinGecko Proxy listening on http://${host}:${port} (tier=${getApiTier()})`);
  });
}
