/**
 * Direct Solana JSON-RPC telemetry client for SeekerShield.
 * Verifies real on-chain Mint/Freeze Authorities, Top-10 Holder Concentration,
 * SOL/SPL wallet balances, and Seeker Genesis Token (SGT) / SKR detection.
 */

const TOKEN_PROGRAM = "TokenkegQfeZyiNwAJbNbGKPFXCWuBvf9Ss623VQ5DA";
const TOKEN_2022_PROGRAM = "TokenzQdBNbLqP5VEhdkAS6EPFLC1PHnBqCXEpPxuEb";

// Known Seeker / Solana Mobile ecosystem identifiers (SKR & Seeker Genesis Token collection/authority)
const SEEKER_SGT_MINT_AUTHORITY = "GT2zuHVaZQYZSyQMgJPLzvkmyztfyXg2NJunqFp4p3A4";
const SKR_KNOWN_SYMBOLS = new Set(["SKR", "SGT"]);

function getRpcUrl(cluster = "mainnet-beta") {
  if (cluster === "devnet") {
    return process.env.SOLANA_DEVNET_RPC_URL || "https://api.devnet.solana.com";
  }
  return process.env.SOLANA_RPC_URL || "https://api.mainnet-beta.solana.com";
}

async function rpcCall(method, params, cluster = "mainnet-beta") {
  const res = await fetch(getRpcUrl(cluster), {
    method: "POST",
    headers: { "content-type": "application/json" },
    body: JSON.stringify({ jsonrpc: "2.0", id: 1, method, params }),
    signal: AbortSignal.timeout(10_000),
  });
  if (!res.ok) {
    throw new Error(`Solana RPC HTTP ${res.status}`);
  }
  const json = await res.json();
  if (json.error) {
    throw new Error(`Solana RPC error: ${json.error.message || JSON.stringify(json.error)}`);
  }
  return json.result;
}

export async function getMintSecurityInfo(mint, cluster = "mainnet-beta") {
  const account = await rpcCall("getAccountInfo", [mint, { encoding: "jsonParsed" }], cluster);
  const parsed = account?.value?.data?.parsed;
  const info = parsed?.info;
  if (!info) return null;

  return {
    program: account?.value?.owner === TOKEN_2022_PROGRAM ? "spl-token-2022" : "spl-token",
    decimals: info.decimals ?? 0,
    supply: info.supply ?? "0",
    mintAuthority: info.mintAuthority ?? null,
    freezeAuthority: info.freezeAuthority ?? null,
    isInitialized: Boolean(info.isInitialized),
    extensions: Array.isArray(info.extensions) ? info.extensions.map((e) => e.extension) : [],
  };
}

export async function getHolderConcentration(mint, totalSupplyRaw, cluster = "mainnet-beta") {
  const supplyNum = Number(totalSupplyRaw ?? 0);
  if (!Number.isFinite(supplyNum) || supplyNum <= 0) return null;

  const largest = await rpcCall("getTokenLargestAccounts", [mint], cluster);
  const accounts = largest?.value ?? [];
  if (!accounts.length) return null;

  const top10 = accounts.slice(0, 10);
  const top1Amount = Number(top10[0]?.amount ?? 0);
  const top10Amount = top10.reduce((sum, item) => sum + Number(item.amount ?? 0), 0);

  return {
    top1Pct: (top1Amount / supplyNum) * 100,
    top10Pct: (top10Amount / supplyNum) * 100,
    largestAccounts: top10.slice(0, 5).map((a) => ({
      address: a.address,
      uiAmountString: a.uiAmountString,
      pctOfSupply: Number(((Number(a.amount ?? 0) / supplyNum) * 100).toFixed(2)),
    })),
  };
}

export async function getWalletOnchainState(walletAddress, cluster = "mainnet-beta") {
  const [balanceRes, splRes, token2022Res] = await Promise.all([
    rpcCall("getBalance", [walletAddress], cluster),
    rpcCall("getTokenAccountsByOwner", [walletAddress, { programId: TOKEN_PROGRAM }, { encoding: "jsonParsed" }], cluster),
    rpcCall("getTokenAccountsByOwner", [walletAddress, { programId: TOKEN_2022_PROGRAM }, { encoding: "jsonParsed" }], cluster).catch(() => ({ value: [] })),
  ]);

  const solBalance = Number(balanceRes?.value ?? 0) / 1e9;
  const rawAccounts = [...(splRes?.value ?? []), ...(token2022Res?.value ?? [])];

  const holdings = [];
  let hasSeekerGenesisToken = false;

  for (const item of rawAccounts) {
    const info = item?.account?.data?.parsed?.info;
    if (!info) continue;
    const uiAmount = Number(info.tokenAmount?.uiAmount ?? 0);
    if (uiAmount <= 0) continue;

    // Detect Token-2022 SGT / Seeker ecosystem markers
    const mint = info.mint;
    if (item?.account?.owner === TOKEN_2022_PROGRAM && info.tokenAmount?.decimals === 0 && uiAmount === 1) {
      // Check if mint authority matches Seeker Genesis Token program or known metadata
      const extText = JSON.stringify(info);
      if (extText.includes(SEEKER_SGT_MINT_AUTHORITY) || extText.toLowerCase().includes("seeker")) {
        hasSeekerGenesisToken = true;
      }
    }

    holdings.push({
      mint,
      uiAmount,
      decimals: info.tokenAmount?.decimals ?? 0,
      program: item?.account?.owner === TOKEN_2022_PROGRAM ? "spl-token-2022" : "spl-token",
    });
  }

  return {
    walletAddress,
    cluster,
    solBalance,
    holdings,
    hasSeekerGenesisToken,
    seekerEcosystemMarkers: [...SKR_KNOWN_SYMBOLS],
  };
}
