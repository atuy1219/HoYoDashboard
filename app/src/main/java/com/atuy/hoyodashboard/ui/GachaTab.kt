package com.atuy.hoyodashboard.ui

import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.atuy.hoyodashboard.SecureCookieStore
import com.atuy.hoyodashboard.api.GachaBannerResult
import com.atuy.hoyodashboard.api.GachaLogEntry
import com.atuy.hoyodashboard.api.GachaUrlParser
import com.atuy.hoyodashboard.api.Game
import com.atuy.hoyodashboard.api.Role
import com.atuy.hoyodashboard.data.DashboardRepository
import com.atuy.hoyodashboard.ui.theme.HoYoColors
import com.atuy.hoyodashboard.ui.theme.visualTheme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun GachaTabContent(
    role: Role,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val client = DashboardRepository.gachaClient
    val banners = remember(role.game) { client.bannersFor(role.game) }
    val theme = role.game.visualTheme()

    var selectedBannerIdx by remember(role.uid, role.game) { mutableIntStateOf(0) }
    var filterMode by remember { mutableIntStateOf(0) } // 0: All, 1: ★5/S, 2: ★4/A
    var maxPages by remember(role.uid, role.game, selectedBannerIdx) { mutableIntStateOf(15) }
    var reloadNonce by remember { mutableIntStateOf(0) }

    var savedAuthkey by remember(role.uid, role.game) {
        mutableStateOf(SecureCookieStore.readGachaAuthkey(context, role.game, role.uid))
    }
    var showUrlDialog by remember { mutableStateOf(false) }
    var urlInput by remember { mutableStateOf("") }
    var urlInputError by remember { mutableStateOf<String?>(null) }

    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var result by remember { mutableStateOf<GachaBannerResult?>(null) }

    val activeBanner = banners.getOrElse(selectedBannerIdx) { banners.first() }
    val highRarityLabel = if (role.game == Game.ZZZ) "S級" else "★5"
    val midRarityLabel = if (role.game == Game.ZZZ) "A級" else "★4"

    LaunchedEffect(role.uid, role.game, selectedBannerIdx, savedAuthkey, maxPages, reloadNonce) {
        loading = true
        error = null
        val cookie = withContext(Dispatchers.IO) { SecureCookieStore.read(context) }
        if (cookie.isNullOrBlank()) {
            error = "HoYoLABにログインしてください"
            loading = false
            return@LaunchedEffect
        }
        try {
            result = client.fetchBannerHistory(
                cookie = cookie,
                role = role,
                banner = activeBanner,
                manualAuthkey = savedAuthkey,
                maxPages = maxPages,
                forceRefresh = reloadNonce > 0
            )
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            error = e.message ?: "ガチャ履歴の取得に失敗しました"
            result = null
        } finally {
            loading = false
        }
    }

    Column(
        modifier = modifier
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Banner Selector Chips
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            banners.forEachIndexed { idx, banner ->
                val selected = idx == selectedBannerIdx
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(14.dp))
                        .background(if (selected) theme.accent else HoYoColors.Surface)
                        .border(
                            1.dp,
                            if (selected) theme.accent else HoYoColors.Border,
                            RoundedCornerShape(14.dp)
                        )
                        .clickable { selectedBannerIdx = idx }
                        .padding(horizontal = 14.dp, vertical = 8.dp)
                ) {
                    Text(
                        text = banner.label,
                        style = MaterialTheme.typography.labelMedium,
                        color = if (selected) Color(0xFF0A1229) else HoYoColors.TextPrimary,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                    )
                }
            }
        }

        // Source & Authkey Action Row
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            val sourceLabel = result?.sourceLabel ?: if (savedAuthkey != null) "URL設定済" else "自動取得"
            StatusPill(
                text = sourceLabel,
                textColor = theme.accent,
                backgroundColor = theme.badgeBg
            )
            Spacer(Modifier.weight(1f))
            TextButton(onClick = {
                urlInput = ""
                urlInputError = null
                showUrlDialog = true
            }) {
                Icon(Icons.Rounded.Key, contentDescription = null, modifier = Modifier.size(16.dp), tint = HoYoColors.TextSecondary)
                Spacer(Modifier.width(4.dp))
                Text(if (savedAuthkey != null) "URL変更" else "URL入力", color = HoYoColors.TextSecondary)
            }
            TextButton(onClick = { reloadNonce++ }, enabled = !loading) {
                Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp), tint = theme.accent)
                Spacer(Modifier.width(4.dp))
                Text("更新", color = theme.accent)
            }
        }

        if (loading) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 40.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    CircularProgressIndicator(color = theme.accent)
                    Text(
                        "ガチャ履歴を取得中...",
                        style = MaterialTheme.typography.bodySmall,
                        color = HoYoColors.TextSecondary
                    )
                }
            }
        } else if (error != null) {
            GachaErrorCard(
                game = role.game,
                errorMessage = error.orEmpty(),
                hasManualKey = savedAuthkey != null,
                accent = theme.accent,
                onOpenUrlInput = {
                    urlInput = ""
                    urlInputError = null
                    showUrlDialog = true
                },
                onClearManualKey = {
                    SecureCookieStore.clearGachaAuthkey(context, role.game, role.uid)
                    savedAuthkey = null
                    reloadNonce++
                },
                onRetry = { reloadNonce++ }
            )
        } else {
            val data = result
            if (data != null) {
                PitySummaryCard(
                    data = data,
                    highRarityLabel = highRarityLabel,
                    accent = theme.accent,
                    accentSecondary = theme.accentSecondary
                )

                // Rarity Filter Bar (only when non-5-star records exist)
                if (!data.isFiveStarOnly && data.records.isNotEmpty()) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("すべて", highRarityLabel, midRarityLabel).forEachIndexed { idx, label ->
                            val selected = filterMode == idx
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(if (selected) HoYoColors.SurfaceElevated else HoYoColors.Surface)
                                    .border(
                                        1.dp,
                                        if (selected) theme.accent.copy(alpha = 0.6f) else HoYoColors.Border,
                                        RoundedCornerShape(12.dp)
                                    )
                                    .clickable { filterMode = idx }
                                    .padding(horizontal = 12.dp, vertical = 6.dp)
                            ) {
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (selected) theme.accent else HoYoColors.TextSecondary
                                )
                            }
                        }
                    }
                }

                val filtered = remember(data.records, filterMode, data.isFiveStarOnly) {
                    if (data.isFiveStarOnly || filterMode == 0) data.records
                    else if (filterMode == 1) data.records.filter { it.rarity >= 5 }
                    else data.records.filter { it.rarity == 4 }
                }

                if (filtered.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(18.dp))
                            .background(HoYoColors.Surface)
                            .border(1.dp, HoYoColors.Border, RoundedCornerShape(18.dp))
                            .padding(20.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            "該当する履歴がありません",
                            style = MaterialTheme.typography.bodyMedium,
                            color = HoYoColors.TextSecondary
                        )
                    }
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        filtered.take(200).forEach { record ->
                            GachaRecordRow(
                                record = record,
                                isZzz = role.game == Game.ZZZ,
                                softPity = data.banner.softPity
                            )
                        }
                    }
                }

                // Load deeper history button if we hit the initial page cap
                if (!data.isFiveStarOnly && data.totalPulls >= maxPages * 20 && maxPages < 50) {
                    OutlinedButton(
                        onClick = { maxPages = 50 },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Text("さらに過去の履歴を読み込む（最大1000連）")
                    }
                }
            }
        }
    }

    if (showUrlDialog) {
        AlertDialog(
            onDismissRequest = { showUrlDialog = false },
            containerColor = HoYoColors.Surface,
            titleContentColor = HoYoColors.TextPrimary,
            textContentColor = HoYoColors.TextSecondary,
            title = { Text("ガチャ履歴 URL / authkey 設定") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "ゲーム内の履歴画面から取得したURL（または authkey 本体）を貼り付けてください。自動でデコードして端末内に暗号化保存します。",
                        style = MaterialTheme.typography.bodySmall
                    )
                    OutlinedTextField(
                        value = urlInput,
                        onValueChange = {
                            urlInput = it
                            urlInputError = null
                        },
                        label = { Text("ガチャURL または authkey") },
                        minLines = 3,
                        maxLines = 5,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(onClick = {
                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                            val clip = cm?.primaryClip?.getItemAt(0)?.text?.toString().orEmpty()
                            if (clip.isNotBlank()) {
                                urlInput = clip
                                urlInputError = null
                            }
                        }) {
                            Icon(Icons.Rounded.ContentPaste, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("クリップボードから貼付")
                        }
                        if (savedAuthkey != null) {
                            TextButton(onClick = {
                                SecureCookieStore.clearGachaAuthkey(context, role.game, role.uid)
                                savedAuthkey = null
                                showUrlDialog = false
                                reloadNonce++
                            }) {
                                Text("保存をクリア", color = HoYoColors.Danger)
                            }
                        }
                    }
                    if (urlInputError != null) {
                        Text(urlInputError.orEmpty(), color = HoYoColors.Danger, style = MaterialTheme.typography.bodySmall)
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    val parsed = GachaUrlParser.extractAuthkey(urlInput)
                    if (parsed.isNullOrBlank()) {
                        urlInputError = "有効なURLまたはauthkeyを入力してください"
                    } else {
                        SecureCookieStore.saveGachaAuthkey(context, role.game, role.uid, parsed)
                        savedAuthkey = parsed
                        showUrlDialog = false
                        reloadNonce++
                    }
                }) { Text("保存して読み込む") }
            },
            dismissButton = {
                TextButton(onClick = { showUrlDialog = false }) { Text("キャンセル") }
            }
        )
    }
}

@Composable
private fun PitySummaryCard(
    data: GachaBannerResult,
    highRarityLabel: String,
    accent: Color,
    accentSecondary: Color
) {
    val hardPity = data.banner.hardPity
    val softPity = data.banner.softPity
    val fraction = (data.currentPity.toFloat() / hardPity.toFloat()).coerceIn(0f, 1f)
    val nearPity = data.currentPity >= softPity
    val fiveStars = remember(data.records) { data.records.filter { it.rarity >= 5 } }
    val avgPity = remember(fiveStars) {
        val counts = fiveStars.mapNotNull { it.pityCount?.takeIf { c -> c > 0 } }
        if (counts.isEmpty()) null else "%.1f".format(counts.average())
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(HoYoColors.Surface)
            .border(1.dp, HoYoColors.Border, RoundedCornerShape(22.dp))
            .padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Bottom
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    "現在の天井カウント",
                    style = MaterialTheme.typography.labelMedium,
                    color = HoYoColors.TextSecondary
                )
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(
                        text = data.currentPity.toString(),
                        fontSize = 34.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = if (nearPity) HoYoColors.Warning else HoYoColors.TextPrimary
                    )
                    Text(
                        text = " / $hardPity",
                        style = MaterialTheme.typography.titleMedium,
                        color = HoYoColors.TextSecondary,
                        modifier = Modifier.padding(bottom = 5.dp)
                    )
                }
            }
            val remain = (hardPity - data.currentPity).coerceAtLeast(0)
            StatusPill(
                text = if (nearPity) "仮天井到達 (残$remain)" else "天井まであと ${remain}連",
                textColor = if (nearPity) HoYoColors.Warning else accent,
                backgroundColor = if (nearPity) HoYoColors.WarningBg else accent.copy(alpha = 0.16f)
            )
        }

        GradientProgressBar(
            fraction = fraction,
            startColor = if (nearPity) HoYoColors.Warning else accent,
            endColor = if (nearPity) HoYoColors.Danger else accentSecondary,
            height = 9.dp
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            MiniStatBox(
                label = "総回数",
                value = "${data.totalPulls}連",
                modifier = Modifier.weight(1f)
            )
            MiniStatBox(
                label = "$highRarityLabel 獲得数",
                value = "${fiveStars.size}体",
                valueColor = Color(0xFFF4C562),
                modifier = Modifier.weight(1f)
            )
            MiniStatBox(
                label = "平均天井",
                value = avgPity?.let { "${it}連" } ?: "—",
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun MiniStatBox(
    label: String,
    value: String,
    valueColor: Color = HoYoColors.TextPrimary,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(HoYoColors.SurfaceElevated)
            .padding(vertical = 10.dp, horizontal = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = HoYoColors.TextSecondary)
        Text(value, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = valueColor)
    }
}

@Composable
private fun GachaRecordRow(
    record: GachaLogEntry,
    isZzz: Boolean,
    softPity: Int
) {
    val isHigh = record.rarity >= 5
    val isMid = record.rarity == 4
    val rarityText = when {
        isHigh -> if (isZzz) "S" else "★5"
        isMid -> if (isZzz) "A" else "★4"
        else -> if (isZzz) "B" else "★3"
    }
    val rarityColor = when {
        isHigh -> Color(0xFFF4C562)
        isMid -> Color(0xFFC084FC)
        else -> HoYoColors.TextMuted
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(if (isHigh) Color(0x22F4C562) else HoYoColors.Surface)
            .border(
                1.dp,
                if (isHigh) Color(0x55F4C562) else HoYoColors.Border,
                RoundedCornerShape(16.dp)
            )
            .padding(horizontal = 14.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(rarityColor.copy(alpha = 0.18f)),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = rarityText,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.ExtraBold,
                color = rarityColor
            )
        }

        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = record.name,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = if (isHigh) FontWeight.Bold else FontWeight.Medium,
                    color = if (isHigh) Color(0xFFFFE4A0) else HoYoColors.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                record.isUp?.let { up ->
                    StatusPill(
                        text = if (up) "PU" else "すり抜け",
                        textColor = if (up) HoYoColors.Success else HoYoColors.Danger,
                        backgroundColor = if (up) HoYoColors.SuccessBg else HoYoColors.DangerBg
                    )
                }
            }
            val sub = listOf(record.itemType, record.time).filter { it.isNotBlank() }.joinToString(" · ")
            if (sub.isNotBlank()) {
                Text(
                    text = sub,
                    style = MaterialTheme.typography.labelSmall,
                    color = HoYoColors.TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        record.pityCount?.takeIf { it > 0 }?.let { pity ->
            val pityColor = when {
                pity <= 40 -> HoYoColors.Success
                pity < softPity -> HoYoColors.Warning
                else -> HoYoColors.Danger
            }
            StatusPill(
                text = "${pity}連",
                textColor = pityColor,
                backgroundColor = pityColor.copy(alpha = 0.16f)
            )
        }
    }
}

@Composable
private fun GachaErrorCard(
    game: Game,
    errorMessage: String,
    hasManualKey: Boolean,
    accent: Color,
    onOpenUrlInput: () -> Unit,
    onClearManualKey: () -> Unit,
    onRetry: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(HoYoColors.Surface)
            .border(1.dp, HoYoColors.Border, RoundedCornerShape(20.dp))
            .padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(Icons.Rounded.ErrorOutline, contentDescription = null, tint = HoYoColors.Warning)
            Text(
                "ガチャ履歴を取得できませんでした",
                style = MaterialTheme.typography.titleMedium,
                color = HoYoColors.TextPrimary
            )
        }
        Text(
            errorMessage,
            style = MaterialTheme.typography.bodySmall,
            color = HoYoColors.Danger
        )
        Text(
            when (game) {
                Game.GENSHIN -> "原神の祈願履歴は cookie_token_v2 による自動取得、またはゲーム内の祈願履歴URL（authkey）の貼り付けで閲覧できます。"
                Game.STAR_RAIL -> "崩壊：スターレイルはHoYoLAB戦績（跳躍戦績）または跳躍履歴URLの貼り付けで閲覧できます。"
                Game.ZZZ -> "ゼンレスゾーンゼロはHoYoLAB戦績（変調記録）または変調履歴URLの貼り付けで閲覧できます。"
                else -> "このタイトルはガチャ履歴の取得に対応していません。"
            },
            style = MaterialTheme.typography.bodySmall,
            color = HoYoColors.TextSecondary
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Button(
                onClick = onOpenUrlInput,
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = accent,
                    contentColor = Color(0xFF0A1229)
                )
            ) {
                Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("URL / authkey 入力", fontWeight = FontWeight.Bold)
            }
            OutlinedButton(
                onClick = onRetry,
                shape = RoundedCornerShape(14.dp)
            ) {
                Text("再試行")
            }
        }
        if (hasManualKey) {
            TextButton(onClick = onClearManualKey) {
                Text("保存済みauthkeyを消去して自動取得に戻す", color = HoYoColors.TextSecondary)
            }
        }
    }
}
