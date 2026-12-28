package com.atuy.hoyodashboard.ui

import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ContainedLoadingIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalToggleButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role as SemanticsRole
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.atuy.hoyodashboard.SecureCookieStore
import com.atuy.hoyodashboard.api.GachaBannerResult
import com.atuy.hoyodashboard.api.GachaLogEntry
import com.atuy.hoyodashboard.api.GachaUrlParser
import com.atuy.hoyodashboard.api.Game
import com.atuy.hoyodashboard.api.Role
import com.atuy.hoyodashboard.data.DashboardRepository
import com.atuy.hoyodashboard.ui.theme.tonalRole
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun GachaTabContent(
    role: Role,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val client = DashboardRepository.gachaClient
    val banners = remember(role.game) { client.bannersFor(role.game) }
    val roleColors = role.game.tonalRole()

    var selectedBannerIdx by remember(role.uid, role.game) { mutableIntStateOf(0) }
    var filterMode by remember { mutableIntStateOf(0) }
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
        // Standard M3 FilterChip row for banner selection
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            banners.forEachIndexed { idx, banner ->
                FilterChip(
                    selected = idx == selectedBannerIdx,
                    onClick = { selectedBannerIdx = idx },
                    label = { Text(banner.label) }
                )
            }
        }

        // Source & Authkey actions
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            val sourceLabel = result?.sourceLabel ?: if (savedAuthkey != null) "URL設定済" else "自動取得"
            TonalStatusLabel(
                text = sourceLabel,
                containerColor = roleColors.container,
                contentColor = roleColors.onContainer
            )
            Spacer(Modifier.weight(1f))
            TextButton(onClick = {
                urlInput = ""
                urlInputError = null
                showUrlDialog = true
            }) {
                Icon(Icons.Rounded.Key, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text(if (savedAuthkey != null) "URL変更" else "URL入力")
            }
            TextButton(onClick = { reloadNonce++ }, enabled = !loading) {
                Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("更新")
            }
        }

        if (loading) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 48.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    ContainedLoadingIndicator()
                    Text(
                        text = "ガチャ履歴を取得中...",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        } else if (error != null) {
            GachaErrorCard(
                game = role.game,
                errorMessage = error.orEmpty(),
                hasManualKey = savedAuthkey != null,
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
                    highRarityLabel = highRarityLabel
                )

                // M3 Expressive Connected Toggle Button Group for rarity filter
                if (!data.isFiveStarOnly && data.records.isNotEmpty()) {
                    val options = listOf("すべて", highRarityLabel, midRarityLabel)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween)
                    ) {
                        options.forEachIndexed { idx, label ->
                            val shapes = when (idx) {
                                0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                                options.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                                else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
                            }
                            FilledTonalToggleButton(
                                checked = filterMode == idx,
                                onCheckedChange = { if (it) filterMode = idx },
                                shapes = shapes,
                                modifier = Modifier
                                    .weight(1f)
                                    .semantics { this.role = SemanticsRole.RadioButton }
                            ) {
                                Text(label, maxLines = 1)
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
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = MaterialTheme.shapes.large,
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(24.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "該当する履歴がありません",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                } else {
                    val visible = filtered.take(200)
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        visible.forEachIndexed { index, record ->
                            val itemShape = when {
                                visible.size == 1 -> RoundedCornerShape(20.dp)
                                index == 0 -> RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp, bottomStart = 6.dp, bottomEnd = 6.dp)
                                index == visible.lastIndex -> RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp, bottomStart = 20.dp, bottomEnd = 20.dp)
                                else -> RoundedCornerShape(6.dp)
                            }
                            GachaRecordRow(
                                record = record,
                                isZzz = role.game == Game.ZZZ,
                                softPity = data.banner.softPity,
                                shape = itemShape
                            )
                        }
                    }
                }

                if (!data.isFiveStarOnly && data.totalPulls >= maxPages * 20 && maxPages < 50) {
                    OutlinedButton(
                        onClick = { maxPages = 50 },
                        modifier = Modifier.fillMaxWidth()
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
                            Text("貼付")
                        }
                        if (savedAuthkey != null) {
                            TextButton(onClick = {
                                SecureCookieStore.clearGachaAuthkey(context, role.game, role.uid)
                                savedAuthkey = null
                                showUrlDialog = false
                                reloadNonce++
                            }) {
                                Text("保存をクリア", color = MaterialTheme.colorScheme.error)
                            }
                        }
                    }
                    if (urlInputError != null) {
                        Text(urlInputError.orEmpty(), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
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

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun PitySummaryCard(
    data: GachaBannerResult,
    highRarityLabel: String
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

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.extraLarge,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Bottom
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        text = "現在の天井カウント",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(verticalAlignment = Alignment.Bottom) {
                        Text(
                            text = data.currentPity.toString(),
                            style = MaterialTheme.typography.displaySmallEmphasized,
                            color = if (nearPity) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = " / $hardPity",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(bottom = 5.dp)
                        )
                    }
                }
                val remain = (hardPity - data.currentPity).coerceAtLeast(0)
                TonalStatusLabel(
                    text = if (nearPity) "仮天井到達 (残$remain)" else "天井まであと ${remain}連",
                    containerColor = if (nearPity) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.primaryContainer,
                    contentColor = if (nearPity) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onPrimaryContainer
                )
            }

            ExpressiveResourceProgress(
                fraction = fraction,
                color = if (nearPity) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                isComplete = data.currentPity >= hardPity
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
                    emphasize = true,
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
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun MiniStatBox(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    emphasize: Boolean = false
) {
    Surface(
        modifier = modifier,
        shape = MaterialTheme.shapes.medium,
        color = if (emphasize) {
            MaterialTheme.colorScheme.tertiaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceContainer
        },
        contentColor = if (emphasize) {
            MaterialTheme.colorScheme.onTertiaryContainer
        } else {
            MaterialTheme.colorScheme.onSurface
        }
    ) {
        Column(
            modifier = Modifier.padding(vertical = 10.dp, horizontal = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = if (emphasize) {
                    MaterialTheme.colorScheme.onTertiaryContainer.copy(alpha = 0.8f)
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                }
            )
            Text(
                text = value,
                style = MaterialTheme.typography.titleMediumEmphasized
            )
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun GachaRecordRow(
    record: GachaLogEntry,
    isZzz: Boolean,
    softPity: Int,
    shape: RoundedCornerShape
) {
    val isHigh = record.rarity >= 5
    val isMid = record.rarity == 4
    val rarityText = when {
        isHigh -> if (isZzz) "S" else "★5"
        isMid -> if (isZzz) "A" else "★4"
        else -> if (isZzz) "B" else "★3"
    }
    val containerColor = when {
        isHigh -> MaterialTheme.colorScheme.tertiaryContainer
        else -> MaterialTheme.colorScheme.surfaceContainerLow
    }
    val badgeContainer = when {
        isHigh -> MaterialTheme.colorScheme.tertiary
        isMid -> MaterialTheme.colorScheme.secondaryContainer
        else -> MaterialTheme.colorScheme.surfaceContainerHighest
    }
    val badgeContent = when {
        isHigh -> MaterialTheme.colorScheme.onTertiary
        isMid -> MaterialTheme.colorScheme.onSecondaryContainer
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }

    ListItem(
        modifier = Modifier.clip(shape),
        colors = ListItemDefaults.colors(
            containerColor = containerColor,
            contentColor = if (isHigh) MaterialTheme.colorScheme.onTertiaryContainer else MaterialTheme.colorScheme.onSurface,
            supportingContentColor = if (isHigh) MaterialTheme.colorScheme.onTertiaryContainer.copy(alpha = 0.8f) else MaterialTheme.colorScheme.onSurfaceVariant
        ),
        leadingContent = {
            Surface(
                modifier = Modifier.size(36.dp),
                shape = MaterialTheme.shapes.small,
                color = badgeContainer,
                contentColor = badgeContent
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text(
                        text = rarityText,
                        style = MaterialTheme.typography.labelLargeEmphasized
                    )
                }
            }
        },
        supportingContent = {
            val sub = listOf(record.itemType, record.time).filter { it.isNotBlank() }.joinToString(" · ")
            if (sub.isNotBlank()) {
                Text(text = sub, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        },
        trailingContent = {
            record.pityCount?.takeIf { it > 0 }?.let { pity ->
                val isLate = pity >= softPity
                TonalStatusLabel(
                    text = "${pity}連",
                    containerColor = if (isLate) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.primaryContainer,
                    contentColor = if (isLate) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onPrimaryContainer
                )
            }
        }
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = record.name,
                style = if (isHigh) MaterialTheme.typography.titleSmallEmphasized else MaterialTheme.typography.bodyLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false)
            )
            record.isUp?.let { up ->
                TonalStatusLabel(
                    text = if (up) "PU" else "すり抜け",
                    containerColor = if (up) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.errorContainer,
                    contentColor = if (up) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onErrorContainer
                )
            }
        }
    }
}

@Composable
private fun GachaErrorCard(
    game: Game,
    errorMessage: String,
    hasManualKey: Boolean,
    onOpenUrlInput: () -> Unit,
    onClearManualKey: () -> Unit,
    onRetry: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.extraLarge,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Icons.Rounded.ErrorOutline, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                Text(
                    text = "ガチャ履歴を取得できませんでした",
                    style = MaterialTheme.typography.titleMedium
                )
            }
            Text(
                text = errorMessage,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error
            )
            Text(
                text = when (game) {
                    Game.GENSHIN -> "原神の祈願履歴は cookie_token_v2 による自動取得、またはゲーム内の祈願履歴URL（authkey）の貼り付けで閲覧できます。"
                    Game.STAR_RAIL -> "崩壊：スターレイルはHoYoLAB戦績（跳躍戦績）または跳躍履歴URLの貼り付けで閲覧できます。"
                    Game.ZZZ -> "ゼンレスゾーンゼロはHoYoLAB戦績（変調記録）または変調履歴URLの貼り付けで閲覧できます。"
                    else -> "このタイトルはガチャ履歴の取得に対応していません。"
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = onOpenUrlInput,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("URL / authkey 入力")
                }
                OutlinedButton(onClick = onRetry) {
                    Text("再試行")
                }
            }
            if (hasManualKey) {
                TextButton(onClick = onClearManualKey) {
                    Text("保存済みauthkeyを消去して自動取得に戻す")
                }
            }
        }
    }
}
