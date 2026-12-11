# SeekerShield — Native Solana Seeker Pre-Swap Safety & Tap-to-Pay App

> **CoinGecko × Superteam × Solana Mobile Long Tail Hackathon — Seeker Mobile Apps Track**
> *Scaffolded directly from `npx solana-mobile@latest create -t kotlin-compose-minimal` (Native Kotlin + Jetpack Compose + Seeker Connect / MWA 2.0).*
> *Built from scratch between December 1–15, 2026.*

**SeekerShield** is a native Android app built specifically for **Solana Seeker** phones — turning live **CoinGecko API** long-tail market data and direct **Solana RPC** security telemetry into features that **only make sense on a phone**:

1. **Camera QR Pre-Swap Rug & Liquidity Scanner** — Point your phone camera at any Solana token QR or Solana Pay QR (or share a token address straight from Telegram/X via the **Android Share Sheet**). SeekerShield instantly computes a **0–100 Safety Score** (`SAFE / CAUTION / HIGH_RISK / DANGER`) combining live **CoinGecko Onchain** pool liquidity, 24h volume, pool age, and 24h buy/sell order flow with direct **Solana RPC** SPL/Token-2022 Mint Authority, Freeze Authority, and Top-10 Holder Concentration checks — then lets you sign a **Pre-Swap Safety Attestation** via **Seeker Connect / Mobile Wallet Adapter (MWA)**.
2. **NFC & QR Local-Fiat Tap-to-Pay Checkout** — Merchants price bills in `MXN, USD, EUR, GBP, BRL, PHP`; customers pay in **SOL, USDC, JUP, BONK**, or any long-tail Solana token. Live CoinGecko fiat & on-chain quotes verify DEX liquidity depth and render a crisp **native Solana Pay QR code** + `solana:` NFC NDEF & deep-link wallet handoff.
3. **Native Android Home-Screen Watchlist Widget (`AppWidgetProvider`)** — Pin SeekerShield directly to your Seeker home screen for live **SOL price + 24h move** and your last audited token safety score with 1-tap sync.
4. **Native Background Price Alerts (`WorkManager` + Android Notification Channels)** — Monitor any of the 51M+ Solana tokens covered by CoinGecko in the background and receive real native Android push notifications when thresholds are crossed.
5. **Seeker Genesis Token (SGT) & SKR Wallet Inspection** — Connects via **Seeker Connect / MWA** (supports Seeker Seed Vault, Phantom, Solflare, and Solana Mobile Fake Wallet on Mainnet-Beta or Devnet) and inspects connected Token-2022 accounts for Seeker Genesis Token verification.
6. **Zero API Keys in APK Architecture** — Ships a dedicated `proxy-backend/` Node.js server so `COINGECKO_API_KEY` stays strictly server-side (and gracefully supports keyless public CoinGecko/GeckoTerminal mode out-of-the-box so judges can test the APK immediately upon install!).

---

## Installable APK

Download and install the compiled, signed APK directly on any Solana Seeker, Android device, or Android Emulator with Fake Wallet:

- **[Direct Download: `SeekerShield-v1.0.0.apk` (13 MB)](https://github.com/Otniel959/seekershield-solana-mobile/raw/main/releases/SeekerShield-v1.0.0.apk)**
- **[View Release `v1.0.0` on GitHub](https://github.com/Otniel959/seekershield-solana-mobile/releases/tag/v1.0.0)**

---

## Screenshots

| Pre-Swap Camera QR Safety Shield | Local-Fiat Tap-to-Pay QR POS | Native Alerts & Seeker Connect Wallet |
|---|---|---|
| ![Shield Scanner](screenshots/01-shield-scanner.png) | ![Tap-to-Pay QR](screenshots/02-tap-to-pay.png) | ![Wallet & Widget](screenshots/03-wallet-alerts.png) |

---

## How CoinGecko API is Used

All market prices, fiat exchange rates, liquidity reserves, 24h volumes, buy/sell ratios, and trending Solana pools come live from the **CoinGecko API** (attributed on every screen and on the Android Home-Screen Widget):

- **Onchain Token & Top Pools** (`/onchain/networks/solana/tokens/{mint}?include=top_pools`): powers real-time USD price, total DEX liquidity reserve, pool creation timestamp, 24h volume, and 24h buy/sell counts.
- **Trending Long-Tail Solana Pools** (`/onchain/networks/solana/trending_pools`): powers the live mobile discovery feed for 1-tap auditing.
- **Multi-Fiat Simple Price** (`/simple/price`): powers real-time conversion across `MXN, USD, EUR, GBP, BRL, PHP` for Tap-to-Pay merchant checkouts, wallet digests, and the Home-Screen Widget.
- **Multi-Token Onchain Price** (`/onchain/simple/networks/solana/token_price/{mints}`): powers background `WorkManager` alerts and SPL portfolio valuation.

*Data powered by [CoinGecko API](https://www.coingecko.com/en/api).*

---

## How Solana Mobile is Used

- **Scaffolded from Official Template**: Created with `npx solana-mobile@latest create seekershield -t kotlin-compose-minimal`.
- **Seeker Connect + Mobile Wallet Adapter (MWA)**: Uses `com.solanamobile:seeker-connect:0.2.0` and `com.solanamobile:seeker-connect-compose:0.2.0` (`SeekerConnect`, `MwaSeekerLink`, `SharedPreferencesAuthorizationCache`, `SeekerConnectButton`, `SeekerConnectDialogs`) for one-tap wallet connect, session restoration, and Ed25519 `signMessages` Pre-Swap Safety Attestations on both Mainnet-Beta and Devnet.
- **Native Android Phone Capabilities**:
  - Camera QR scanner (`zxing-android-embedded`, zero Play Services dependency for AOSP/Seeker).
  - NFC `NDEF_DISCOVERED` + `solana:` URI deep-link handler + Android `ACTION_SEND` Share Sheet receiver.
  - Home-Screen `AppWidgetProvider` (`SeekerWatchlistWidgetProvider`).
  - Background `WorkManager` (`AlertCheckWorker`) + Android 13+ `POST_NOTIFICATIONS` channel.
- **Direct Solana RPC Telemetry**: Calls `getAccountInfo` (`jsonParsed`), `getTokenLargestAccounts`, `getBalance`, and `getTokenAccountsByOwner` across both SPL Token and Token-2022 programs (including Seeker Genesis Token / SGT detection).

---

## Quick Start & Build From Source

### 1. Run the Zero-Key-in-APK CoinGecko Proxy Backend (Recommended for Analyst/Pro Key)

```bash
cd proxy-backend
cp .env.example .env
# Add your COINGECKO_API_KEY in .env (never commit .env!)
npm test
npm start
```

### 2. Run Android Unit Tests & Build the APK

```bash
./gradlew testDebugUnitTest assembleDebug
# APK output: app/build/outputs/apk/debug/app-debug.apk
```

### 3. Test with Solana Mobile Fake Wallet on Emulator or Device

1. Install `SeekerShield-v1.0.0.apk` and the official Solana Mobile Fake Wallet.
2. Open SeekerShield → **Wallet** tab → tap **Connect with Seeker** → authorize in Fake Wallet.
3. Tap **Shield** → audit JUP, BONK, or any trending Solana pool → tap **Sign Pre-Swap Safety Attestation (MWA)** to verify live signing.
4. Tap **Tap-to-Pay** → enter `500 MXN` → tap **Generate Solana Pay QR & Quote**.
5. Tap **Alerts** → tap **Test Push Now** to see a live Android CoinGecko notification.
6. Long-press your Android home screen → **Widgets** → add **SeekerShield Live Watchlist**.

---

## Security & API Key Hygiene

- **Zero API keys** exist anywhere in the Android codebase, `BuildConfig`, `strings.xml`, or APK resources.
- `proxy-backend/.env.example` documents all optional server-side environment variables; `.env` is strictly gitignored.

---

## License

MIT
