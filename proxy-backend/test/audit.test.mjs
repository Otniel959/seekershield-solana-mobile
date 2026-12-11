import test from "node:test";
import assert from "node:assert/strict";
import { computeRiskAssessment } from "../src/riskEngine.mjs";

test("Safe blue-chip token scores >= 85 and SAFE", () => {
  const result = computeRiskAssessment({
    token: { totalReserveUsd: 1_500_000, volume24hUsd: 2_000_000 },
    topPool: {
      reserveUsd: 1_200_000,
      poolCreatedAt: "2024-03-19T00:00:00Z",
      buys24h: 450,
      sells24h: 410,
    },
    mintInfo: { mintAuthority: null, freezeAuthority: null },
    holderConcentration: { top1Pct: 12.4, top10Pct: 38.2 },
  });

  assert.equal(result.verdict, "SAFE");
  assert.ok(result.score >= 85, `Expected >= 85, got ${result.score}`);
  assert.equal(result.flags.length, 0);
  assert.ok(result.positives.length >= 3);
});

test("Rug-risk token with active mint/freeze authority and thin liquidity scores DANGER", () => {
  const result = computeRiskAssessment({
    token: { totalReserveUsd: 4_200, volume24hUsd: 350 },
    topPool: {
      reserveUsd: 4_200,
      poolCreatedAt: new Date(Date.now() - 2 * 3_600_000).toISOString(),
      buys24h: 10,
      sells24h: 45,
    },
    mintInfo: {
      mintAuthority: "7jHGjfwer6d7eMjvPuHJdxpRxsQk7TDZ7BxVyHEFpump",
      freezeAuthority: "7jHGjfwer6d7eMjvPuHJdxpRxsQk7TDZ7BxVyHEFpump",
    },
    holderConcentration: { top1Pct: 62.0, top10Pct: 88.5 },
  });

  assert.equal(result.verdict, "DANGER");
  assert.ok(result.score < 40, `Expected < 40, got ${result.score}`);
  assert.ok(result.flags.some((f) => f.id === "MINT_AUTHORITY_ACTIVE"));
  assert.ok(result.flags.some((f) => f.id === "FREEZE_AUTHORITY_ACTIVE"));
  assert.ok(result.flags.some((f) => f.id === "VERY_THIN_LIQUIDITY"));
});
