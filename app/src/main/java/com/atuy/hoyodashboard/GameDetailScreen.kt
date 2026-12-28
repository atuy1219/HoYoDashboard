package com.atuy.hoyodashboard

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CardGiftcard
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Redeem
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRowDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.atuy.hoyodashboard.api.ApiAccount
import com.atuy.hoyodashboard.api.DailyNote
import com.atuy.hoyodashboard.api.DashboardItem
import com.atuy.hoyodashboard.api.Game
import com.atuy.hoyodashboard.api.Role
import com.atuy.hoyodashboard.data.DashboardRepository
import com.atuy.hoyodashboard.ui.GachaTabContent
import com.atuy.hoyodashboard.ui.GameBadgeIcon
import com.atuy.hoyodashboard.ui.GradientProgressBar
import com.atuy.hoyodashboard.ui.StatusPill
import com.atuy.hoyodashboard.ui.TimeFormatters
import com.atuy.hoyodashboard.ui.theme.HoYoColors
import com.atuy.hoyodashboard.ui.theme.visualTheme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

@Composable
internal fun GameDetailScreen(
    item: DashboardItem,
    onBack: () -> Unit,
    onRefresh: () -> Unit
) {
    BackHandler(onBack = onBack)

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var selectedTab by remember { mutableIntStateOf(0) }
    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var actionFeedback by remember { mutableStateOf<String?>(null) }
    var showRedeemDialog by remember { mutableStateOf(false) }
    var redeemCodeText by remember { mutableStateOf("") }
    var actionBusy by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        while (true) {
            delay(30_000L)
            nowMs = System.currentTimeMillis()
        }
    }

    val liveItem = remember(item, nowMs) { item.estimatedAt(nowMs) }
    val game = liveItem.role.game
    val theme = game.visualTheme()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(HoYoColors.Background)
            .safeDrawingPadding()
    ) {
        // Branded Detail Header
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.verticalGradient(
                        listOf(theme.cardTint, HoYoColors.Background)
                    )
                )
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBack) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = "戻る",
                        tint = HoYoColors.TextPrimary
                    )
                }
                GameBadgeIcon(game = game, size = 34.dp)
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        text = game.label,
                        style = MaterialTheme.typography.titleLarge,
                        color = HoYoColors.TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.clickable {
                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                            cm?.setPrimaryClip(ClipData.newPlainText("UID", liveItem.role.uid))
                            actionFeedback = "UID (${liveItem.role.uid}) をコピーしました"
                        }
                    ) {
                        Text(
                            text = "${liveItem.role.nickname} · ${liveItem.role.uid}",
                            style = MaterialTheme.typography.bodySmall,
                            color = HoYoColors.TextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Icon(
                            imageVector = Icons.Rounded.ContentCopy,
                            contentDescription = "UIDコピー",
                            tint = HoYoColors.TextMuted,
                            modifier = Modifier.size(12.dp)
                        )
                    }
                }
                IconButton(onClick = onRefresh) {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = "更新",
                        tint = HoYoColors.TextPrimary
                    )
                }
            }

            PrimaryTabRow(
                selectedTabIndex = selectedTab,
                containerColor = Color.Transparent,
                contentColor = theme.accent,
                indicator = {
                    TabRowDefaults.PrimaryIndicator(
                        modifier = Modifier.tabIndicatorOffset(selectedTab, matchContentSize = false),
                        color = theme.accent
                    )
                },
                divider = { HorizontalDivider(color = HoYoColors.Border) }
            ) {
                listOf("ステータス", "ガチャ", "戦績", "API").forEachIndexed { index, title ->
                    Tab(
                        selected = selectedTab == index,
                        onClick = { selectedTab = index },
                        selectedContentColor = theme.accent,
                        unselectedContentColor = HoYoColors.TextSecondary,
                        text = {
                            Text(
                                text = title,
                                maxLines = 1,
                                fontWeight = if (selectedTab == index) FontWeight.Bold else FontWeight.Medium
                            )
                        }
                    )
                }
            }
        }

        if (actionFeedback != null) {
            Surface(
                color = HoYoColors.SurfaceElevated,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp)
                    .border(1.dp, theme.accent.copy(alpha = 0.35f), RoundedCornerShape(12.dp))
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = actionFeedback.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = HoYoColors.TextPrimary,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(onClick = { actionFeedback = null }) {
                        Text("閉じる", color = theme.accent)
                    }
                }
            }
        }

        when (selectedTab) {
            0 -> StatusTabContent(
                item = liveItem,
                nowMs = nowMs,
                actionBusy = actionBusy,
                onCheckIn = {
                    scope.launch {
                        actionBusy = true
                        actionFeedback = DashboardRepository.claimDailyCheckIn(context, listOf(liveItem.role))
                        actionBusy = false
                    }
                },
                onOpenRedeem = { showRedeemDialog = true },
                modifier = Modifier.weight(1f)
            )
            1 -> GachaTabContent(
                role = liveItem.role,
                modifier = Modifier.weight(1f)
            )
            2 -> ChronicleSummaryTab(
                role = liveItem.role,
                modifier = Modifier.weight(1f)
            )
            3 -> Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp)
            ) {
                UpstreamApiExplorer(liveItem.role)
            }
        }
    }

    if (showRedeemDialog) {
        AlertDialog(
            onDismissRequest = { if (!actionBusy) showRedeemDialog = false },
            containerColor = HoYoColors.Surface,
            titleContentColor = HoYoColors.TextPrimary,
            textContentColor = HoYoColors.TextSecondary,
            title = { Text("交換コードを使用") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("${game.label} (${liveItem.role.uid}) に交換コードを適用します。")
                    OutlinedTextField(
                        value = redeemCodeText,
                        onValueChange = { redeemCodeText = it.trim() },
                        label = { Text("交換コード") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    enabled = redeemCodeText.isNotBlank() && !actionBusy,
                    onClick = {
                        val code = redeemCodeText
                        showRedeemDialog = false
                        scope.launch {
                            actionBusy = true
                            val cookie = withContext(Dispatchers.IO) { SecureCookieStore.read(context) }
                            actionFeedback = if (cookie.isNullOrBlank()) {
                                "HoYoLABにログインしてください"
                            } else {
                                try {
                                    DashboardRepository.upstreamActions.redeemCode(
                                        cookie,
                                        ApiAccount.from(liveItem.role),
                                        code
                                    )
                                    "交換コード「$code」を適用しました"
                                } catch (e: Exception) {
                                    "交換失敗: ${e.message ?: "不明なエラー"}"
                                }
                            }
                            redeemCodeText = ""
                            actionBusy = false
                        }
                    }
                ) { Text("交換する") }
            },
            dismissButton = {
                TextButton(onClick = { showRedeemDialog = false }) { Text("キャンセル") }
            }
        )
    }
}

@Composable
private fun StatusTabContent(
    item: DashboardItem,
    nowMs: Long,
    actionBusy: Boolean,
    onCheckIn: () -> Unit,
    onOpenRedeem: () -> Unit,
    modifier: Modifier = Modifier
) {
    val game = item.role.game
    val note = item.note
    val theme = game.visualTheme()

    Column(
        modifier = modifier
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        if (note != null) {
            HeroNoteCard(note = note, game = game, nowMs = nowMs)
            val milestones = TimeFormatters.upcomingMilestones(
                current = note.resource.current,
                maximum = note.resource.maximum,
                secondsUntilFull = note.secondsUntilFull,
                recoverySecondsPerPoint = game.recoverySecondsPerPoint,
                nowEpochMs = nowMs
            )
            if (milestones.isNotEmpty()) {
                MilestonesCard(
                    resourceLabel = game.resource,
                    milestones = milestones,
                    nowMs = nowMs,
                    accent = theme.accent
                )
            }
        } else {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .background(HoYoColors.Surface)
                    .border(1.dp, HoYoColors.Danger.copy(alpha = 0.4f), RoundedCornerShape(20.dp))
                    .padding(18.dp)
            ) {
                Text(
                    item.error ?: "リアルタイム情報を取得できませんでした",
                    color = HoYoColors.Danger,
                    style = MaterialTheme.typography.bodyMedium
                )
            }
        }

        // Quick Actions Card
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(20.dp))
                .background(HoYoColors.Surface)
                .border(1.dp, HoYoColors.Border, RoundedCornerShape(20.dp))
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text("クイックアクション", style = MaterialTheme.typography.titleMedium, color = HoYoColors.TextPrimary)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = onCheckIn,
                    enabled = !actionBusy,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = theme.accent,
                        contentColor = Color(0xFF0A1229)
                    )
                ) {
                    Icon(Icons.Rounded.CardGiftcard, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("デイリー受取", fontWeight = FontWeight.Bold)
                }
                OutlinedButton(
                    onClick = onOpenRedeem,
                    enabled = !actionBusy,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Icon(Icons.Rounded.Redeem, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("コード交換")
                }
            }
        }

        // Raw Fields (collapsed by default for clean UI & fast layout)
        if (note != null && note.rawFields.isNotEmpty()) {
            var showRaw by remember(note) { mutableStateOf(false) }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .background(HoYoColors.Surface)
                    .border(1.dp, HoYoColors.Border, RoundedCornerShape(20.dp))
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { showRaw = !showRaw }
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Code,
                        contentDescription = null,
                        tint = HoYoColors.TextSecondary,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        "API生フィールド (${note.rawFields.size}件)",
                        style = MaterialTheme.typography.titleMedium,
                        color = HoYoColors.TextPrimary,
                        modifier = Modifier.weight(1f)
                    )
                    Icon(
                        imageVector = if (showRaw) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                        contentDescription = null,
                        tint = HoYoColors.TextSecondary
                    )
                }
                if (showRaw) {
                    HorizontalDivider(color = HoYoColors.Border)
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        note.rawFields.forEach { field ->
                            Row(Modifier.fillMaxWidth()) {
                                Text(
                                    field.name,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = HoYoColors.TextSecondary,
                                    modifier = Modifier.weight(1f)
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    field.value,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = HoYoColors.TextPrimary
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HeroNoteCard(note: DailyNote, game: Game, nowMs: Long) {
    val theme = game.visualTheme()
    val isFull = note.resource.maximum > 0 && note.resource.current >= note.resource.maximum
    val isNearFull = !isFull && note.resource.fraction >= 0.85f

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(HoYoColors.Surface)
            .border(1.dp, HoYoColors.Border, RoundedCornerShape(22.dp))
            .padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Bottom
        ) {
            Column(Modifier.weight(1f)) {
                Text(game.resource, style = MaterialTheme.typography.labelMedium, color = HoYoColors.TextSecondary)
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(
                        text = note.resource.current.toString(),
                        fontSize = 36.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = when {
                            isFull -> HoYoColors.Danger
                            isNearFull -> HoYoColors.Warning
                            else -> HoYoColors.TextPrimary
                        }
                    )
                    Text(
                        text = " / ${note.resource.maximum}",
                        style = MaterialTheme.typography.titleLarge,
                        color = HoYoColors.TextSecondary,
                        modifier = Modifier.padding(bottom = 5.dp)
                    )
                }
            }
            note.secondsUntilFull?.let { sec ->
                Column(horizontalAlignment = Alignment.End) {
                    if (isFull || sec <= 0L) {
                        StatusPill("満タン!", HoYoColors.Danger, HoYoColors.DangerBg)
                    } else {
                        Text(
                            "残り ${TimeFormatters.formatRemainingDuration(sec)}",
                            style = MaterialTheme.typography.titleMedium,
                            color = theme.accent
                        )
                        note.fullAtEpochMs(nowMs)?.let { fullAt ->
                            Text(
                                "${TimeFormatters.formatFullClockTime(fullAt, nowMs)} 満タン",
                                style = MaterialTheme.typography.bodySmall,
                                color = HoYoColors.TextSecondary
                            )
                        }
                    }
                }
            }
        }

        GradientProgressBar(
            fraction = note.resource.fraction,
            startColor = if (isFull) HoYoColors.Danger else theme.accent,
            endColor = if (isFull) Color(0xFFFB7185) else theme.accentSecondary,
            height = 10.dp
        )

        HorizontalDivider(color = HoYoColors.Border)

        val rows = buildList {
            note.daily?.let {
                add("デイリー進捗" to "${it.current} / ${it.maximum}")
            }
            note.dailyCompleted?.let {
                add("デイリー報酬" to if (it) "受取済み" else "未受取")
            }
            note.details.forEach { add(it.name to it.value) }
        }

        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            rows.forEach { (label, value) ->
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        label,
                        style = MaterialTheme.typography.bodyMedium,
                        color = HoYoColors.TextSecondary,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        value,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = if (value == "受取済み" || value == "完了" || value == "使用可能") {
                            HoYoColors.Success
                        } else HoYoColors.TextPrimary
                    )
                }
            }
        }
    }
}

@Composable
private fun MilestonesCard(
    resourceLabel: String,
    milestones: List<Pair<Int, Long>>,
    nowMs: Long,
    accent: Color
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(HoYoColors.Surface)
            .border(1.dp, HoYoColors.Border, RoundedCornerShape(20.dp))
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(Icons.Rounded.Schedule, contentDescription = null, tint = accent, modifier = Modifier.size(18.dp))
            Text("${resourceLabel}の回復予定", style = MaterialTheme.typography.titleMedium, color = HoYoColors.TextPrimary)
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            milestones.forEach { (amount, epochMs) ->
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(12.dp))
                        .background(HoYoColors.SurfaceElevated)
                        .padding(vertical = 10.dp, horizontal = 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        amount.toString(),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = accent
                    )
                    Text(
                        TimeFormatters.formatFullClockTime(epochMs, nowMs),
                        style = MaterialTheme.typography.labelSmall,
                        color = HoYoColors.TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

private data class StatTile(val label: String, val value: String)

@Composable
private fun ChronicleSummaryTab(role: Role, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val client = DashboardRepository.upstreamClient
    val account = remember(role) { ApiAccount.from(role) }
    val theme = role.game.visualTheme()

    var loading by remember(role) { mutableStateOf(true) }
    var error by remember(role) { mutableStateOf<String?>(null) }
    var stats by remember(role) { mutableStateOf<List<StatTile>>(emptyList()) }
    var reloadKey by remember(role) { mutableIntStateOf(0) }

    LaunchedEffect(role, reloadKey) {
        loading = true
        error = null
        val cookie = withContext(Dispatchers.IO) { SecureCookieStore.read(context) }
        if (cookie.isNullOrBlank()) {
            error = "HoYoLABにログインしてください"
            loading = false
            return@LaunchedEffect
        }
        val methodName = when (role.game) {
            Game.GENSHIN -> "get_partial_genshin_user"
            Game.STAR_RAIL -> "get_starrail_user"
            Game.ZZZ -> "get_zzz_user"
        }
        try {
            val json = client.call(cookie, account, methodName, forceRefresh = reloadKey > 0)
            stats = extractChronicleStats(role.game, json)
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            error = e.message ?: "戦績の取得に失敗しました"
        } finally {
            loading = false
        }
    }

    Column(
        modifier = modifier
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                "戦績サマリー",
                style = MaterialTheme.typography.titleLarge,
                color = HoYoColors.TextPrimary,
                modifier = Modifier.weight(1f)
            )
            TextButton(onClick = { reloadKey++ }, enabled = !loading) {
                Text("再取得", color = theme.accent)
            }
        }

        if (loading) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 36.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    CircularProgressIndicator(color = theme.accent)
                    Text("戦績データを読み込み中...", style = MaterialTheme.typography.bodySmall, color = HoYoColors.TextSecondary)
                }
            }
        } else if (error != null) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(HoYoColors.DangerBg)
                    .padding(16.dp)
            ) {
                Text(error.orEmpty(), color = HoYoColors.Danger, style = MaterialTheme.typography.bodyMedium)
            }
        } else if (stats.isEmpty()) {
            Text("表示できる戦績データがありません", color = HoYoColors.TextSecondary)
        } else {
            stats.chunked(2).forEach { pair ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    pair.forEach { tile ->
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(18.dp))
                                .background(HoYoColors.Surface)
                                .border(1.dp, HoYoColors.Border, RoundedCornerShape(18.dp))
                                .padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                tile.label,
                                style = MaterialTheme.typography.labelSmall,
                                color = HoYoColors.TextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                tile.value,
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                                color = HoYoColors.TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    if (pair.size == 1) Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}

private fun extractChronicleStats(game: Game, data: JSONObject): List<StatTile> = buildList {
    val stats = data.optJSONObject("stats") ?: data
    fun addIfPresent(label: String, key: String, obj: JSONObject = stats) {
        val raw = obj.opt(key)?.takeUnless { it == JSONObject.NULL }?.toString()?.takeIf { it.isNotBlank() }
        if (raw != null) add(StatTile(label, raw))
    }

    when (game) {
        Game.GENSHIN -> {
            val roleObj = data.optJSONObject("role")
            roleObj?.optInt("level", 0)?.takeIf { it > 0 }?.let { add(StatTile("冒険ランク", "AR $it")) }
            addIfPresent("活動日数", "active_day_number")
            addIfPresent("アチーブメント", "achievement_number")
            addIfPresent("キャラクター数", "avatar_number")
            addIfPresent("深境螺旋", "spiral_abyss")
            addIfPresent("幻想シアター", "role_combat")
            addIfPresent("ワープポイント", "way_point_number")
            addIfPresent("秘境開放", "domain_number")
            addIfPresent("豪華な宝箱", "luxurious_chest_number")
            addIfPresent("貴重な宝箱", "precious_chest_number")
        }
        Game.STAR_RAIL -> {
            data.optInt("level", 0).takeIf { it > 0 }?.let { add(StatTile("開拓レベル", "Lv.$it")) }
            addIfPresent("活動日数", "active_days")
            addIfPresent("所持キャラ数", "avatar_num")
            addIfPresent("アチーブメント", "achievement_num")
            addIfPresent("戦利品", "chest_num")
            addIfPresent("忘却の庭", "abyss_process")
            addIfPresent("夢境のパス", "dream_paster_num")
        }
        Game.ZZZ -> {
            addIfPresent("活動日数", "active_days")
            addIfPresent("所持エージェント", "avatar_num")
            addIfPresent("ボンプ数", "buddy_num")
            addIfPresent("実績", "achievement_count")
            addIfPresent("零号ホロウ進捗", "world_level_name")
            val roleObj = data.optJSONObject("role")
            roleObj?.optInt("level", 0)?.takeIf { it > 0 }?.let { add(StatTile("インターノットLv", "Lv.$it")) }
        }
    }
}
