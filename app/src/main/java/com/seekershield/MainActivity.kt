package com.seekershield

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.nfc.NfcAdapter
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBox
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import com.seekershield.data.RiskVerdict
import com.seekershield.data.SeekerRepository
import com.seekershield.data.TokenAuditResult
import com.seekershield.ui.QrUtils
import com.seekershield.ui.theme.CautionAmber
import com.seekershield.ui.theme.DangerRed
import com.seekershield.ui.theme.SafeGreen
import com.seekershield.ui.theme.SeekershieldTheme
import com.seekershield.ui.theme.SolGreen
import com.seekershield.ui.theme.SolMuted
import com.seekershield.ui.theme.SolPurple
import com.seekershield.ui.theme.SolSurface
import com.seekershield.ui.theme.SolSurfaceVariant
import com.solanamobile.seekerconnect.compose.SeekerConnectButton
import com.solanamobile.seekerconnect.compose.SeekerConnectDialogs
import kotlin.math.roundToInt

class MainActivity : ComponentActivity() {

    private val viewModel: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handleIncomingIntent(intent)

        setContent {
            SeekershieldTheme {
                val state by viewModel.uiState.collectAsStateWithLifecycle()
                var selectedTab by remember { mutableIntStateOf(0) }

                val notifPermissionLauncher = rememberLauncherForActivityResult(
                    ActivityResultContracts.RequestPermission(),
                ) { }

                LaunchedEffect(Unit) {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    }
                }

                val qrLauncher = rememberLauncherForActivityResult(ScanContract()) { result ->
                    val scanned = result.contents
                    if (!scanned.isNullOrBlank()) {
                        selectedTab = 0
                        viewModel.handleScannedOrSharedInput(scanned, "Camera QR")
                    }
                }

                fun launchCameraQrScanner() {
                    val opts = ScanOptions().apply {
                        setDesiredBarcodeFormats(ScanOptions.QR_CODE)
                        setPrompt("Point camera at a Solana token or Solana Pay QR")
                        setBeepEnabled(false)
                        setOrientationLocked(false)
                    }
                    qrLauncher.launch(opts)
                }

                Scaffold(
                    modifier = Modifier.fillMaxSize(),
                    bottomBar = {
                        NavigationBar(containerColor = SolSurface) {
                            NavigationBarItem(
                                selected = selectedTab == 0,
                                onClick = { selectedTab = 0 },
                                icon = { Icon(Icons.Default.Lock, contentDescription = "Shield") },
                                label = { Text("Shield") },
                            )
                            NavigationBarItem(
                                selected = selectedTab == 1,
                                onClick = { selectedTab = 1 },
                                icon = { Icon(Icons.Default.ShoppingCart, contentDescription = "Tap-to-Pay") },
                                label = { Text("Tap-to-Pay") },
                            )
                            NavigationBarItem(
                                selected = selectedTab == 2,
                                onClick = { selectedTab = 2 },
                                icon = { Icon(Icons.Default.Notifications, contentDescription = "Alerts") },
                                label = { Text("Alerts") },
                            )
                            NavigationBarItem(
                                selected = selectedTab == 3,
                                onClick = { selectedTab = 3 },
                                icon = { Icon(Icons.Default.AccountBox, contentDescription = "Wallet") },
                                label = { Text("Wallet") },
                            )
                        }
                    },
                ) { innerPadding ->
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding),
                    ) {
                        TopHeaderBar(
                            state = state,
                            onCycleFiat = {
                                val fiats = listOf("MXN", "USD", "EUR", "GBP", "BRL", "PHP")
                                val next = fiats[(fiats.indexOf(state.fiatCode) + 1) % fiats.size]
                                viewModel.setFiatCode(next)
                            },
                            onScanQr = { launchCameraQrScanner() },
                        )

                        when (selectedTab) {
                            0 -> ShieldScannerTab(
                                state = state,
                                onMintChange = viewModel::updateMintInput,
                                onAudit = { viewModel.auditToken(it) },
                                onScanQr = { launchCameraQrScanner() },
                                onSignAttestation = { viewModel.signPreSwapAttestation(this@MainActivity) },
                                onConnect = { viewModel.connect(this@MainActivity) },
                                onRefreshTrending = viewModel::refreshTrending,
                            )
                            1 -> TapToPayTab(
                                state = state,
                                onUpdateFields = viewModel::updatePayFields,
                                onGenerateQuote = viewModel::generateFiatQuote,
                                onOpenSolanaPay = { uri ->
                                    runCatching {
                                        startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(uri)))
                                    }
                                },
                            )
                            2 -> AlertsTab(
                                state = state,
                                onAddAlert = viewModel::addAlert,
                                onDeleteAlert = viewModel::deleteAlert,
                                onCheckNow = viewModel::checkAlertsNowAndNotify,
                            )
                            3 -> WalletTab(
                                state = state,
                                onConnect = { viewModel.connect(this@MainActivity) },
                                onSignMessage = {
                                    viewModel.signCustomMessage(
                                        this@MainActivity,
                                        "SeekerShield Verified Session (${state.cluster})",
                                    )
                                },
                                onDisconnect = viewModel::disconnect,
                                onSelectCluster = viewModel::setCluster,
                                onUpdateProxy = viewModel::updateProxyUrl,
                                onRefreshWallet = { viewModel.refreshWalletSummary() },
                            )
                        }
                    }
                }

                SeekerConnectDialogs(viewModel.dialogs)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun handleIncomingIntent(intent: Intent?) {
        if (intent == null) return
        val extraMint = intent.getStringExtra("extra_mint")
        if (!extraMint.isNullOrBlank()) {
            viewModel.handleScannedOrSharedInput(extraMint, "Alert Notification")
            return
        }
        when (intent.action) {
            Intent.ACTION_VIEW, NfcAdapter.ACTION_NDEF_DISCOVERED -> {
                intent.dataString?.let {
                    val label = if (intent.action == NfcAdapter.ACTION_NDEF_DISCOVERED) "NFC Tap" else "Solana Deep-Link"
                    viewModel.handleScannedOrSharedInput(it, label)
                }
            }
            Intent.ACTION_SEND -> {
                intent.getStringExtra(Intent.EXTRA_TEXT)?.let {
                    viewModel.handleScannedOrSharedInput(it, "Android Share Sheet")
                }
            }
        }
    }
}

@Composable
private fun TopHeaderBar(
    state: MainUiState,
    onCycleFiat: () -> Unit,
    onScanQr: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(SolSurface)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column {
            Text(
                text = "SeekerShield",
                fontWeight = FontWeight.ExtraBold,
                fontSize = 19.sp,
                color = SolGreen,
            )
            Text(
                text = if (state.walletAddress != null) {
                    "Seeker • ${state.walletAddress.take(4)}…${state.walletAddress.takeLast(4)}"
                } else {
                    "Pre-Swap Safety & Tap-to-Pay"
                },
                fontSize = 11.sp,
                color = SolMuted,
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            AssistChip(onClick = onCycleFiat, label = { Text(state.fiatCode, fontWeight = FontWeight.Bold) })
            Button(
                onClick = onScanQr,
                colors = ButtonDefaults.buttonColors(containerColor = SolGreen, contentColor = Color(0xFF03150D)),
                shape = RoundedCornerShape(12.dp),
            ) {
                Icon(Icons.Default.Search, contentDescription = "Scan QR", modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Scan", fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun ShieldScannerTab(
    state: MainUiState,
    onMintChange: (String) -> Unit,
    onAudit: (String) -> Unit,
    onScanQr: () -> Unit,
    onSignAttestation: () -> Unit,
    onConnect: () -> Unit,
    onRefreshTrending: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        state.intakeBanner?.let { banner ->
            Card(colors = CardDefaults.cardColors(containerColor = SolPurple.copy(alpha = 0.22f))) {
                Text(banner, modifier = Modifier.padding(12.dp), fontSize = 12.sp, color = Color.White)
            }
        }

        Card(colors = CardDefaults.cardColors(containerColor = SolSurface), shape = RoundedCornerShape(16.dp)) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Scan Before You Buy", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                Text(
                    "Point your camera at a token QR, share from Telegram/X, or paste any Solana mint address.",
                    fontSize = 12.sp,
                    color = SolMuted,
                )
                OutlinedTextField(
                    value = state.mintInput,
                    onValueChange = onMintChange,
                    label = { Text("Solana Token Mint or solana: URI") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = { onAudit(state.mintInput) },
                        enabled = !state.isAuditing,
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(if (state.isAuditing) "Auditing…" else "Run Safety Audit", fontWeight = FontWeight.Bold)
                    }
                    OutlinedButton(onClick = onScanQr) {
                        Icon(Icons.Default.Search, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("QR")
                    }
                }
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    listOf(
                        "JUP" to SeekerRepository.JUP_MINT,
                        "BONK" to SeekerRepository.BONK_MINT,
                        "USDC" to SeekerRepository.USDC_MINT,
                    ).forEach { (sym, mint) ->
                        AssistChip(onClick = { onAudit(mint) }, label = { Text(sym) })
                    }
                }
            }
        }

        if (state.isAuditing) {
            Box(Modifier.fillMaxWidth().padding(20.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = SolGreen)
            }
        }

        state.auditError?.let { err ->
            Card(colors = CardDefaults.cardColors(containerColor = DangerRed.copy(alpha = 0.2f))) {
                Text(err, modifier = Modifier.padding(14.dp), color = Color.White, fontSize = 13.sp)
            }
        }

        state.auditResult?.let { audit ->
            AuditResultCard(
                audit = audit,
                walletConnected = state.walletAddress != null,
                isWalletBusy = state.isWalletBusy,
                walletStatus = state.walletStatusMessage,
                onSignAttestation = onSignAttestation,
                onConnect = onConnect,
            )
        }

        Card(colors = CardDefaults.cardColors(containerColor = SolSurface), shape = RoundedCornerShape(16.dp)) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Live Trending Solana Pools", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                    Text(
                        text = if (state.isLoadingTrending) "Syncing…" else "↻ Refresh",
                        color = SolGreen,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.clickable { onRefreshTrending() },
                    )
                }
                Text("Data powered by CoinGecko API • Tap any pool to audit", fontSize = 11.sp, color = SolMuted)

                state.trendingPools.take(6).forEach { pool ->
                    val changeColor = if (pool.priceChange24h >= 0) SafeGreen else DangerRed
                    val sign = if (pool.priceChange24h >= 0) "+" else ""
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(SolSurfaceVariant)
                            .clickable { onAudit(pool.mint) }
                            .padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(pool.name, fontWeight = FontWeight.Bold, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                "Liq ${fmtUsd(pool.reserveUsd)} • Vol ${fmtUsd(pool.volume24hUsd)}",
                                fontSize = 11.sp,
                                color = SolMuted,
                            )
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text(fmtUsd(pool.priceUsd), fontWeight = FontWeight.Bold, fontSize = 13.sp)
                            Text("$sign${"%.1f".format(pool.priceChange24h)}%", color = changeColor, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AuditResultCard(
    audit: TokenAuditResult,
    walletConnected: Boolean,
    isWalletBusy: Boolean,
    walletStatus: String?,
    onSignAttestation: () -> Unit,
    onConnect: () -> Unit,
) {
    val accent = when (audit.risk.verdict) {
        RiskVerdict.SAFE -> SafeGreen
        RiskVerdict.CAUTION -> CautionAmber
        RiskVerdict.HIGH_RISK, RiskVerdict.DANGER -> DangerRed
    }

    Card(
        colors = CardDefaults.cardColors(containerColor = accent.copy(alpha = 0.12f)),
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, accent.copy(alpha = 0.5f), RoundedCornerShape(16.dp)),
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("${audit.name} (${audit.symbol})", fontWeight = FontWeight.ExtraBold, fontSize = 18.sp)
                    Text(
                        "${audit.mintSecurity?.program ?: "Solana SPL"} • ${audit.topPoolName ?: "DEX Pool"}",
                        fontSize = 12.sp,
                        color = SolMuted,
                    )
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color.Black.copy(alpha = 0.45f))
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                ) {
                    Text("${audit.risk.score}/100", fontWeight = FontWeight.Black, fontSize = 20.sp, color = accent)
                }
            }

            Text(audit.risk.summary, fontSize = 13.sp, color = Color.White)

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MetricTile("Price (${audit.fiatCode})", "${"%.4f".format(audit.priceFiat)}", Modifier.weight(1f))
                MetricTile("Liquidity", fmtUsd(audit.totalReserveUsd), Modifier.weight(1f))
                MetricTile("24h Vol", fmtUsd(audit.volume24hUsd), Modifier.weight(1f))
            }

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MetricTile(
                    "Mint Auth",
                    if (audit.mintSecurity == null) "N/A" else if (audit.mintSecurity.mintAuthority == null) "Revoked ✓" else "Active ⚠",
                    Modifier.weight(1f),
                )
                MetricTile(
                    "Freeze Auth",
                    if (audit.mintSecurity == null) "N/A" else if (audit.mintSecurity.freezeAuthority == null) "Revoked ✓" else "Active ⚠",
                    Modifier.weight(1f),
                )
                MetricTile(
                    "Top 10 Hold",
                    audit.mintSecurity?.top10HolderPct?.let { "${"%.1f".format(it)}%" } ?: "N/A",
                    Modifier.weight(1f),
                )
            }

            if (audit.risk.flags.isNotEmpty()) {
                Text("Risk Flags", fontWeight = FontWeight.Bold, color = DangerRed, fontSize = 13.sp)
                audit.risk.flags.forEach { flag ->
                    Text("• ${flag.title}: ${flag.detail}", fontSize = 12.sp, color = Color(0xFFFCA5A5))
                }
            }

            if (audit.risk.positives.isNotEmpty()) {
                Text("Verified Signals", fontWeight = FontWeight.Bold, color = SolGreen, fontSize = 13.sp)
                audit.risk.positives.forEach { pos ->
                    Text("✓ $pos", fontSize = 12.sp, color = Color(0xFFDCFCE7))
                }
            }

            if (walletConnected) {
                Button(
                    onClick = onSignAttestation,
                    enabled = !isWalletBusy,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Sign Pre-Swap Safety Attestation (MWA)", fontWeight = FontWeight.Bold)
                }
            } else {
                SeekerConnectButton(onClick = onConnect, enabled = !isWalletBusy)
            }

            walletStatus?.let { status ->
                Text(status, fontSize = 11.sp, color = SolGreen)
            }

            Text(audit.attribution, fontSize = 11.sp, color = SolMuted)
        }
    }
}

@Composable
private fun TapToPayTab(
    state: MainUiState,
    onUpdateFields: (String, String, String, String, String) -> Unit,
    onGenerateQuote: () -> Unit,
    onOpenSolanaPay: (String) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Card(colors = CardDefaults.cardColors(containerColor = SolSurface), shape = RoundedCornerShape(16.dp)) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Tap-to-Pay / Local Fiat Checkout", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                Text(
                    "Price in MXN, USD, EUR, GBP, BRL, or PHP. CoinGecko quotes live Solana token amounts and checks DEX liquidity before generating a Solana Pay QR / NFC URI.",
                    fontSize = 12.sp,
                    color = SolMuted,
                )
                OutlinedTextField(
                    value = state.payAmountInput,
                    onValueChange = { onUpdateFields(it, state.payFiatCode, state.payTokenMint, state.payMerchantLabel, state.payRecipientInput) },
                    label = { Text("Bill Amount (${state.payFiatCode})") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    listOf("MXN", "USD", "EUR", "GBP", "BRL", "PHP").forEach { code ->
                        FilterChip(
                            selected = state.payFiatCode == code,
                            onClick = { onUpdateFields(state.payAmountInput, code, state.payTokenMint, state.payMerchantLabel, state.payRecipientInput) },
                            label = { Text(code) },
                        )
                    }
                }
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    listOf(
                        "SOL" to SeekerRepository.SOL_MINT,
                        "USDC" to SeekerRepository.USDC_MINT,
                        "JUP" to SeekerRepository.JUP_MINT,
                        "BONK" to SeekerRepository.BONK_MINT,
                    ).forEach { (sym, mint) ->
                        FilterChip(
                            selected = state.payTokenMint == mint,
                            onClick = { onUpdateFields(state.payAmountInput, state.payFiatCode, mint, state.payMerchantLabel, state.payRecipientInput) },
                            label = { Text("Pay in $sym") },
                        )
                    }
                }
                OutlinedTextField(
                    value = state.payMerchantLabel,
                    onValueChange = { onUpdateFields(state.payAmountInput, state.payFiatCode, state.payTokenMint, it, state.payRecipientInput) },
                    label = { Text("Merchant Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = state.payRecipientInput,
                    onValueChange = { onUpdateFields(state.payAmountInput, state.payFiatCode, state.payTokenMint, state.payMerchantLabel, it) },
                    label = { Text("Merchant Solana Address (auto-fills on connect)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Button(
                    onClick = onGenerateQuote,
                    enabled = !state.isQuoting,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(if (state.isQuoting) "Quoting live CoinGecko rate…" else "Generate Solana Pay QR & Quote", fontWeight = FontWeight.Bold)
                }
            }
        }

        state.payError?.let { err ->
            Card(colors = CardDefaults.cardColors(containerColor = DangerRed.copy(alpha = 0.2f))) {
                Text(err, modifier = Modifier.padding(14.dp), color = Color.White)
            }
        }

        state.payQuote?.let { q ->
            val qrBitmap = remember(q.solanaPayUri) { QrUtils.generateQrBitmap(q.solanaPayUri, 520) }
            Card(colors = CardDefaults.cardColors(containerColor = SolSurface), shape = RoundedCornerShape(16.dp)) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        "${"%.2f".format(q.fiatAmount)} ${q.fiatCode} = ${"%.5f".format(q.tokenAmount)} ${q.symbol}",
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 18.sp,
                        color = SolGreen,
                    )
                    Text(
                        "≈ \$${"%.2f".format(q.amountUsd)} USD • Liquidity: ${if (q.liquiditySufficient) "Safe Depth ✓" else "Thin Pool ⚠"}",
                        fontSize = 12.sp,
                        color = SolMuted,
                    )
                    qrBitmap?.let { bmp ->
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(16.dp))
                                .background(Color.White)
                                .padding(12.dp),
                        ) {
                            Image(
                                bitmap = bmp.asImageBitmap(),
                                contentDescription = "Solana Pay QR Code",
                                modifier = Modifier.size(210.dp),
                            )
                        }
                    }
                    Button(
                        onClick = { onOpenSolanaPay(q.solanaPayUri) },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("Open in Solana Wallet (MWA / Solana Pay)", fontWeight = FontWeight.Bold)
                    }
                    Text(q.attribution, fontSize = 11.sp, color = SolMuted)
                }
            }
        }
    }
}

@Composable
private fun AlertsTab(
    state: MainUiState,
    onAddAlert: (String, String, String, Double) -> Unit,
    onDeleteAlert: (String) -> Unit,
    onCheckNow: () -> Unit,
) {
    var symbol by remember { mutableStateOf("SOL") }
    var mint by remember { mutableStateOf(SeekerRepository.SOL_MINT) }
    var direction by remember { mutableStateOf("BELOW") }
    var target by remember { mutableStateOf("55.0") }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Card(colors = CardDefaults.cardColors(containerColor = SolSurface), shape = RoundedCornerShape(16.dp)) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Native Background Price Alerts", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                Text(
                    "Powered by Android WorkManager + CoinGecko API. Monitors any Solana token in the background and pushes native alerts to your phone.",
                    fontSize = 12.sp,
                    color = SolMuted,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = symbol,
                        onValueChange = { symbol = it },
                        label = { Text("Symbol") },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        value = target,
                        onValueChange = { target = it },
                        label = { Text("Target USD") },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                }
                OutlinedTextField(
                    value = mint,
                    onValueChange = { mint = it },
                    label = { Text("Solana Token Mint") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = direction == "BELOW", onClick = { direction = "BELOW" }, label = { Text("Drops Below") })
                    FilterChip(selected = direction == "ABOVE", onClick = { direction = "ABOVE" }, label = { Text("Rises Above") })
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = {
                            val t = target.toDoubleOrNull()
                            if (t != null && t > 0 && mint.length >= 32) {
                                onAddAlert(mint.trim(), symbol.ifBlank { "TOKEN" }, direction, t)
                            }
                        },
                        modifier = Modifier.weight(1f),
                    ) {
                        Text("Save Alert", fontWeight = FontWeight.Bold)
                    }
                    OutlinedButton(onClick = onCheckNow) {
                        Text("Test Push Now")
                    }
                }
                state.alertFeedback?.let {
                    Text(it, fontSize = 12.sp, color = SolGreen)
                }
            }
        }

        state.alerts.forEach { rule ->
            Card(colors = CardDefaults.cardColors(containerColor = SolSurface), shape = RoundedCornerShape(14.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("${rule.symbol} ${rule.direction} \$${"%.4f".format(rule.targetUsd)}", fontWeight = FontWeight.Bold)
                        Text(
                            rule.lastCheckedUsd?.let { "Live: \$${"%.4f".format(it)} • ${if (rule.triggered) "TRIGGERED" else "Watching"}" }
                                ?: "Scheduled via WorkManager (15m interval)",
                            fontSize = 11.sp,
                            color = if (rule.triggered) SolGreen else SolMuted,
                        )
                    }
                    OutlinedButton(onClick = { onDeleteAlert(rule.id) }) {
                        Text("Remove")
                    }
                }
            }
        }

        Text("Data powered by CoinGecko API", fontSize = 11.sp, color = SolMuted)
    }
}

@Composable
private fun WalletTab(
    state: MainUiState,
    onConnect: () -> Unit,
    onSignMessage: () -> Unit,
    onDisconnect: () -> Unit,
    onSelectCluster: (String) -> Unit,
    onUpdateProxy: (String) -> Unit,
    onRefreshWallet: () -> Unit,
) {
    var proxyInput by remember(state.proxyBaseUrl) { mutableStateOf(state.proxyBaseUrl) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Card(colors = CardDefaults.cardColors(containerColor = SolSurface), shape = RoundedCornerShape(16.dp)) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Seeker Connect / MWA Wallet", fontWeight = FontWeight.Bold, fontSize = 17.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = state.cluster == "mainnet-beta",
                        onClick = { onSelectCluster("mainnet-beta") },
                        label = { Text("Mainnet-Beta") },
                    )
                    FilterChip(
                        selected = state.cluster == "devnet",
                        onClick = { onSelectCluster("devnet") },
                        label = { Text("Devnet") },
                    )
                }

                if (state.walletAddress == null) {
                    SeekerConnectButton(onClick = onConnect, enabled = !state.isWalletBusy)
                    Text(
                        "Works with Solana Seeker Seed Vault, Phantom, Solflare, and Solana Mobile Fake Wallet.",
                        fontSize = 12.sp,
                        color = SolMuted,
                    )
                } else {
                    Text(
                        "Connected: ${state.walletAddress.take(8)}…${state.walletAddress.takeLast(8)}",
                        fontWeight = FontWeight.Bold,
                        color = SolGreen,
                    )
                    state.walletSummary?.let { w ->
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            MetricTile("SOL Balance", "${"%.4f".format(w.solBalance)}", Modifier.weight(1f))
                            MetricTile("Value (${w.fiatCode})", "${"%.2f".format(w.totalFiat)}", Modifier.weight(1f))
                            MetricTile("SPL Tokens", "${w.splTokenCount}", Modifier.weight(1f))
                        }
                        Card(
                            colors = CardDefaults.cardColors(
                                containerColor = if (w.hasSeekerGenesisToken) SolGreen.copy(alpha = 0.18f) else SolSurfaceVariant,
                            ),
                        ) {
                            Text(
                                text = if (w.hasSeekerGenesisToken) {
                                    "✓ Seeker Genesis Token (SGT) Verified on Wallet"
                                } else {
                                    "Seeker SGT Check: Ready (connect Seeker device wallet holding SGT/SKR for verified badge)"
                                },
                                modifier = Modifier.padding(12.dp),
                                fontSize = 12.sp,
                                color = if (w.hasSeekerGenesisToken) SolGreen else SolMuted,
                            )
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = onSignMessage, enabled = !state.isWalletBusy, modifier = Modifier.weight(1f)) {
                            Text("Sign Proof (MWA)")
                        }
                        OutlinedButton(onClick = onRefreshWallet) {
                            Text("Sync")
                        }
                    }
                    OutlinedButton(onClick = onDisconnect, modifier = Modifier.fillMaxWidth()) {
                        Text("Disconnect Wallet")
                    }
                }

                state.walletStatusMessage?.let {
                    Text(it, fontSize = 12.sp, color = SolGreen)
                }
            }
        }

        Card(colors = CardDefaults.cardColors(containerColor = SolSurface), shape = RoundedCornerShape(16.dp)) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Zero-Key-in-APK Proxy Settings", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                Text(
                    "SeekerShield never bundles CoinGecko API keys inside the APK. Point to your self-hosted proxy-backend/ URL (using Analyst/Pro keys server-side), or leave blank for keyless public CoinGecko/GeckoTerminal mode.",
                    fontSize = 12.sp,
                    color = SolMuted,
                )
                OutlinedTextField(
                    value = proxyInput,
                    onValueChange = { proxyInput = it },
                    label = { Text("Proxy Base URL (optional, e.g. http://10.0.2.2:8787)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Button(onClick = { onUpdateProxy(proxyInput) }) {
                    Text("Save Proxy URL")
                }
                Text("Data powered by CoinGecko API • Add the SeekerShield Widget from your Android home screen!", fontSize = 11.sp, color = SolMuted)
            }
        }
    }
}

@Composable
private fun MetricTile(label: String, value: String, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(SolSurfaceVariant)
            .padding(10.dp),
    ) {
        Text(label, fontSize = 10.sp, color = SolMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.height(2.dp))
        Text(value, fontWeight = FontWeight.Bold, fontSize = 13.sp, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

private fun fmtUsd(amount: Double): String = when {
    amount >= 1_000_000.0 -> "\$${"%.2f".format(amount / 1_000_000.0)}M"
    amount >= 1_000.0 -> "\$${"%.1f".format(amount / 1_000.0)}K"
    amount >= 1.0 -> "\$${"%.2f".format(amount)}"
    amount > 0.0 -> "\$${"%.6f".format(amount)}"
    else -> "\$0.00"
}
