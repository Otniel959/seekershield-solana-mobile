/**
 * CoinGecko API + Onchain Solana Client
 * Automatically uses Analyst/Pro API when COINGECKO_API_KEY is configured on the server,
 * and gracefully falls back to CoinGecko Public / GeckoTerminal Solana Onchain endpoints.
 * Keys NEVER leave the server or enter the Android APK.
 */

const PRO_BASE = "https://pro-api.coingecko.com/api/v3";
const PUBLIC_BASE = "https://api.coingecko.com/api/v3";
const GECKOTERMINAL_BASE = "https://api.geckoterminal.com/api/v2";

const ATTRIBUTION = {
  text: "Powered by CoinGecko API",
  url: "https://www.coingecko.com/en/api",
};

const cache = new Map();

function getCached(key) {
  const hit = cache.get(key);
  if (hit && Date.now() < hit.expiresAt) return hit.value;
  cache.delete(key);
  return null;
}

function setCached(key, value, ttlMs = 30_000) {
  cache.set(key, { value, expiresAt: Date.now() + ttlMs });
}

export function getApiTier() {
  if (process.env.COINGECKO_API_KEY) return "pro";
  if (process.env.COINGECKO_DEMO_API_KEY) return "demo";
  return "public";
}

async function fetchJson(url, headers = {}) {
  const res = await fetch(url, {
    headers: {
      accept: "application/json",
      "user-agent": "SeekerShield/1.0 (+https://github.com/Otniel959/seekershield-solana-mobile)",
      ...headers,
    },
    signal: AbortSignal.timeout(12_000),
  });
  if (!res.ok) {
    const body = await res.text().catch(() => "");
    throw new Error(`HTTP ${res.status} from ${url}: ${body.slice(0, 180)}`);
  }
  return res.json();
}

async function fetchOnchain(path) {
  const proKey = process.env.COINGECKO_API_KEY;
  if (proKey) {
    return fetchJson(`${PRO_BASE}/onchain${path}`, { "x-cg-pro-api-key": proKey });
  }
  return fetchJson(`${GECKOTERMINAL_BASE}${path}`);
}

async function fetchSimplePrice(ids, vsCurrencies) {
  const proKey = process.env.COINGECKO_API_KEY;
  const demoKey = process.env.COINGECKO_DEMO_API_KEY;
  const qs = `ids=${encodeURIComponent(ids)}&vs_currencies=${encodeURIComponent(vsCurrencies)}&include_24hr_change=true`;
  if (proKey) {
    return fetchJson(`${PRO_BASE}/simple/price?${qs}`, { "x-cg-pro-api-key": proKey });
  }
  const headers = demoKey ? { "x-cg-demo-api-key": demoKey } : {};
  return fetchJson(`${PUBLIC_BASE}/simple/price?${qs}`, headers);
}

export async function getSolanaTokenOnchain(mint) {
  const cacheKey = `token:${mint}`;
  const cached = getCached(cacheKey);
  if (cached) return cached;

  const data = await fetchOnchain(`/networks/solana/tokens/${encodeURIComponent(mint)}?include=top_pools`);
  const attrs = data?.data?.attributes ?? {};
  const topPoolRaw = Array.isArray(data?.included) ? data.included[0] : null;
  const poolAttrs = topPoolRaw?.attributes ?? {};

  const result = {
    token: {
      mint,
      name: attrs.name ?? "Unknown Token",
      symbol: attrs.symbol ?? "???",
      imageUrl: attrs.image_url ?? null,
      decimals: attrs.decimals ?? null,
      priceUsd: Number(attrs.price_usd ?? 0),
      fdvUsd: Number(attrs.fdv_usd ?? 0),
      marketCapUsd: Number(attrs.market_cap_usd ?? 0),
      totalReserveUsd: Number(attrs.total_reserve_in_usd ?? 0),
      volume24hUsd: Number(attrs.volume_usd?.h24 ?? 0),
      priceChange24h: Number(poolAttrs.price_change_percentage?.h24 ?? 0),
      coingeckoCoinId: attrs.coingecko_coin_id ?? null,
    },
    topPool: topPoolRaw
      ? {
          address: poolAttrs.address ?? null,
          name: poolAttrs.name ?? null,
          reserveUsd: Number(poolAttrs.reserve_in_usd ?? 0),
          volume24hUsd: Number(poolAttrs.volume_usd?.h24 ?? 0),
          priceChange1h: Number(poolAttrs.price_change_percentage?.h1 ?? 0),
          priceChange24h: Number(poolAttrs.price_change_percentage?.h24 ?? 0),
          poolCreatedAt: poolAttrs.pool_created_at ?? null,
          buys24h: Number(poolAttrs.transactions?.h24?.buys ?? 0),
          sells24h: Number(poolAttrs.transactions?.h24?.sells ?? 0),
          buyers24h: Number(poolAttrs.transactions?.h24?.buyers ?? 0),
          sellers24h: Number(poolAttrs.transactions?.h24?.sellers ?? 0),
          dexId: topPoolRaw.relationships?.dex?.data?.id ?? "solana-dex",
        }
      : null,
    attribution: ATTRIBUTION,
  };

  setCached(cacheKey, result, 25_000);
  return result;
}

export async function getTrendingSolanaPools(limit = 15) {
  const cacheKey = `trending:${limit}`;
  const cached = getCached(cacheKey);
  if (cached) return cached;

  const data = await fetchOnchain(`/networks/solana/trending_pools?page=1`);
  const pools = (data?.data ?? []).slice(0, limit).map((item) => {
    const a = item.attributes ?? {};
    const baseTokenId = item.relationships?.base_token?.data?.id ?? "";
    const mint = baseTokenId.startsWith("solana_") ? baseTokenId.slice("solana_".length) : baseTokenId;
    return {
      poolAddress: a.address,
      name: a.name,
      mint,
      priceUsd: Number(a.base_token_price_usd ?? 0),
      reserveUsd: Number(a.reserve_in_usd ?? 0),
      volume24hUsd: Number(a.volume_usd?.h24 ?? 0),
      priceChange24h: Number(a.price_change_percentage?.h24 ?? 0),
      buys24h: Number(a.transactions?.h24?.buys ?? 0),
      sells24h: Number(a.transactions?.h24?.sells ?? 0),
      poolCreatedAt: a.pool_created_at ?? null,
      dexId: item.relationships?.dex?.data?.id ?? "solana-dex",
    };
  });

  const payload = { pools, attribution: ATTRIBUTION, updatedAt: new Date().toISOString() };
  setCached(cacheKey, payload, 30_000);
  return payload;
}

export async function getFiatRates(vsCurrencies = "usd,mxn,eur,gbp,brl,cad,aud,php,ngn,jpy") {
  const cacheKey = `fiat:${vsCurrencies}`;
  const cached = getCached(cacheKey);
  if (cached) return cached;

  const data = await fetchSimplePrice("solana,usd-coin,bonk,jupiter-exchange-solana", vsCurrencies);
  const payload = { prices: data, attribution: ATTRIBUTION, updatedAt: new Date().toISOString() };
  setCached(cacheKey, payload, 30_000);
  return payload;
}

export async function getMultiTokenPricesUsd(mints) {
  if (!mints.length) return {};
  const unique = [...new Set(mints)].slice(0, 30);
  const cacheKey = `multi:${unique.sort().join(",")}`;
  const cached = getCached(cacheKey);
  if (cached) return cached;

  const data = await fetchOnchain(`/simple/networks/solana/token_price/${unique.join(",")}`);
  const prices = data?.data?.attributes?.token_prices ?? {};
  const normalized = {};
  for (const [k, v] of Object.entries(prices)) {
    normalized[k] = Number(v);
  }
  setCached(cacheKey, normalized, 25_000);
  return normalized;
}
