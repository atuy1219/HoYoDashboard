package com.atuy.hoyodashboard.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.Login
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CardGiftcard
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material.icons.rounded.Widgets
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.atuy.hoyodashboard.api.DashboardItem
import com.atuy.hoyodashboard.data.DashboardState
import com.atuy.hoyodashboard.ui.theme.HoYoColors
import com.atuy.hoyodashboard.ui.theme.visualTheme
import kotlinx.coroutines.delay

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DashboardScreen(
    state: DashboardState,
    onLoginClick: () -> Unit,
    onRefresh: () -> Unit,
    onSelectItem: (DashboardItem) -> Unit,
    onClaimDailyRewards: () -> Unit,
    onDismissCheckInMessage: () -> Unit,
    onUnlink: () -> Unit,
    onPinAllGamesWidget: () -> Unit,
    onPinSingleGameWidget: () -> Unit,
    canPinWidget: Boolean
) {
    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var showMenuSheet by remember { mutableStateOf(false) }

    // Live 30-second ticker so estimated resin/stamina/battery and relative sync time stay fresh
    LaunchedEffect(state.linked) {
        while (state.linked) {
            delay(30_000L)
            nowMs = System.currentTimeMillis()
        }
    }
    LaunchedEffect(state.lastUpdatedEpochMs) {
        nowMs = System.currentTimeMillis()
    }

    val pullState = rememberPullToRefreshState()

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        Color(0xFF0E1528),
                        HoYoColors.Background,
                        HoYoColors.Background
                    )
                )
            )
            .safeDrawingPadding()
    ) {
        Column(Modifier.fillMaxSize()) {
            DashboardTopBar(
                linked = state.linked,
                isRefreshing = state.isRefreshing,
                lastUpdatedEpochMs = state.lastUpdatedEpochMs,
                nowMs = nowMs,
                onRefresh = onRefresh,
                onOpenMenu = { showMenuSheet = true }
            )

            AnimatedVisibility(
                visible = state.isRefreshing && state.items.isNotEmpty(),
                enter = fadeIn(),
                exit = fadeOut()
            ) {
                LinearProgressIndicator(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(2.dp),
                    color = HoYoColors.BrandPrimary,
                    trackColor = Color.Transparent
                )
            }

            if (!state.linked) {
                UnlinkedWelcomeContent(
                    onLoginClick = onLoginClick,
                    modifier = Modifier.weight(1f)
                )
            } else {
                PullToRefreshBox(
                    isRefreshing = state.isRefreshing && state.items.isNotEmpty(),
                    onRefresh = onRefresh,
                    state = pullState,
                    indicator = {
                        PullToRefreshDefaults.Indicator(
                            state = pullState,
                            isRefreshing = state.isRefreshing && state.items.isNotEmpty(),
                            containerColor = HoYoColors.SurfaceElevated,
                            color = HoYoColors.BrandPrimary,
                            modifier = Modifier.align(Alignment.TopCenter)
                        )
                    },
                    modifier = Modifier.weight(1f)
                ) {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        if (state.error != null) {
                            item(key = "error_banner") {
                                ErrorBanner(message = state.error, onRetry = onRefresh)
                            }
                        }

                        if (state.checkInMessage != null) {
                            item(key = "checkin_banner") {
                                CheckInResultBanner(
                                    message = state.checkInMessage,
                                    onDismiss = onDismissCheckInMessage
                                )
                            }
                        }

                        if (state.isInitialLoad && state.items.isEmpty()) {
                            items(3) { ShimmerDashboardCard() }
                        } else if (state.items.isEmpty() && !state.isRefreshing) {
                            item(key = "empty_accounts") {
                                EmptyAccountsCard(onRefresh = onRefresh)
                            }
                        } else {
                            item(key = "overview_strip") {
                                QuickOverviewStrip(
                                    items = state.items,
                                    nowMs = nowMs,
                                    isCheckingIn = state.isCheckingIn,
                                    onClaimDailyRewards = onClaimDailyRewards,
                                    onOpenWidgets = { showMenuSheet = true }
                                )
                            }

                            items(
                                items = state.items,
                                key = { "${it.role.game.name}_${it.role.uid}" }
                            ) { item ->
                                GameStatusCard(
                                    item = item,
                                    nowMs = nowMs,
                                    onClick = { onSelectItem(item) }
                                )
                            }

                            item(key = "bottom_spacer") {
                                Spacer(Modifier.height(12.dp))
                            }
                        }
                    }
                }
            }
        }
    }

    if (showMenuSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showMenuSheet = false },
            sheetState = sheetState,
            containerColor = HoYoColors.Surface,
            contentColor = HoYoColors.TextPrimary
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    "ウィジェット・設定",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.height(2.dp))

                SheetActionRow(
                    icon = Icons.Rounded.Widgets,
                    tint = HoYoColors.BrandPrimary,
                    title = "全ゲーム総合ウィジェットを追加",
                    subtitle = if (canPinWidget) "ホーム画面に全ゲームの状況を一覧表示" else "ホーム画面長押し > ウィジェットから追加可能",
                    onClick = {
                        showMenuSheet = false
                        onPinAllGamesWidget()
                    }
                )
                SheetActionRow(
                    icon = Icons.Rounded.AutoAwesome,
                    tint = HoYoColors.BrandSecondary,
                    title = "個別ゲームウィジェットを追加",
                    subtitle = if (canPinWidget) "選択した1ゲームを大きく表示（2x2 / 4x1）" else "ホーム画面長押し > ウィジェットから追加可能",
                    onClick = {
                        showMenuSheet = false
                        onPinSingleGameWidget()
                    }
                )

                if (state.linked) {
                    HorizontalDivider(
                        color = HoYoColors.Border,
                        modifier = Modifier.padding(vertical = 4.dp)
                    )
                    SheetActionRow(
                        icon = Icons.AutoMirrored.Rounded.Logout,
                        tint = HoYoColors.Danger,
                        title = "HoYoLAB連携を解除",
                        subtitle = "保存されたCookieとローカルキャッシュを削除します",
                        onClick = {
                            showMenuSheet = false
                            onUnlink()
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun DashboardTopBar(
    linked: Boolean,
    isRefreshing: Boolean,
    lastUpdatedEpochMs: Long?,
    nowMs: Long,
    onRefresh: () -> Unit,
    onOpenMenu: () -> Unit
) {
    val infiniteTransition = rememberInfiniteTransition(label = "refreshSpin")
    val rotation by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(900, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "refreshAngle"
    )

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 18.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(RoundedCornerShape(11.dp))
                .background(
                    Brush.linearGradient(
                        listOf(HoYoColors.BrandPrimary, HoYoColors.BrandSecondary)
                    )
                ),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Rounded.AutoAwesome,
                contentDescription = null,
                tint = Color(0xFF0A1229),
                modifier = Modifier.size(20.dp)
            )
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = "HoYoDashboard",
                style = MaterialTheme.typography.titleLarge,
                color = HoYoColors.TextPrimary
            )
            if (linked) {
                val statusText = if (isRefreshing) {
                    "最新データを同期中..."
                } else {
                    TimeFormatters.formatRelativeUpdated(lastUpdatedEpochMs, nowMs)
                }
                Text(
                    text = statusText,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (isRefreshing) HoYoColors.BrandPrimary else HoYoColors.TextSecondary
                )
            }
        }
        if (linked) {
            IconButton(onClick = onRefresh, enabled = !isRefreshing) {
                Icon(
                    imageVector = Icons.Rounded.Refresh,
                    contentDescription = "更新",
                    tint = if (isRefreshing) HoYoColors.BrandPrimary else HoYoColors.TextPrimary,
                    modifier = Modifier.rotate(if (isRefreshing) rotation else 0f)
                )
            }
        }
        IconButton(onClick = onOpenMenu) {
            Icon(
                imageVector = Icons.Rounded.MoreVert,
                contentDescription = "メニュー",
                tint = HoYoColors.TextPrimary
            )
        }
    }
}

@Composable
private fun QuickOverviewStrip(
    items: List<DashboardItem>,
    nowMs: Long,
    isCheckingIn: Boolean,
    onClaimDailyRewards: () -> Unit,
    onOpenWidgets: () -> Unit
) {
    val estimated = items.map { it.estimatedAt(nowMs) }
    val nearCapCount = estimated.count { item ->
        val res = item.note?.resource ?: return@count false
        res.maximum > 0 && res.fraction >= 0.85f
    }
    val completedDailies = estimated.count { it.note?.dailyCompleted == true }
    val totalWithNotes = estimated.count { it.note != null }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Surface(
            color = HoYoColors.Surface,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier
                .weight(1f)
                .border(1.dp, HoYoColors.Border, RoundedCornerShape(16.dp))
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (nearCapCount > 0) {
                    Icon(
                        imageVector = Icons.Rounded.WarningAmber,
                        contentDescription = null,
                        tint = HoYoColors.Warning,
                        modifier = Modifier.size(18.dp)
                    )
                    Column {
                        Text(
                            "${nearCapCount}件が満タン間近",
                            style = MaterialTheme.typography.labelMedium,
                            color = HoYoColors.Warning
                        )
                        Text(
                            "デイリー $completedDailies/$totalWithNotes 完了",
                            style = MaterialTheme.typography.labelSmall,
                            color = HoYoColors.TextSecondary
                        )
                    }
                } else {
                    Icon(
                        imageVector = Icons.Rounded.CheckCircle,
                        contentDescription = null,
                        tint = HoYoColors.Success,
                        modifier = Modifier.size(18.dp)
                    )
                    Column {
                        Text(
                            "デイリー $completedDailies / $totalWithNotes",
                            style = MaterialTheme.typography.labelMedium,
                            color = HoYoColors.TextPrimary
                        )
                        Text(
                            "スタミナ余裕あり",
                            style = MaterialTheme.typography.labelSmall,
                            color = HoYoColors.TextSecondary
                        )
                    }
                }
            }
        }

        Surface(
            onClick = { if (!isCheckingIn) onClaimDailyRewards() },
            color = HoYoColors.BrandPrimary.copy(alpha = 0.16f),
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.border(
                1.dp,
                HoYoColors.BrandPrimary.copy(alpha = 0.35f),
                RoundedCornerShape(16.dp)
            )
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (isCheckingIn) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = HoYoColors.BrandPrimary
                    )
                } else {
                    Icon(
                        imageVector = Icons.Rounded.CardGiftcard,
                        contentDescription = null,
                        tint = HoYoColors.BrandPrimary,
                        modifier = Modifier.size(18.dp)
                    )
                }
                Text(
                    "ログイン受取",
                    style = MaterialTheme.typography.labelMedium,
                    color = HoYoColors.BrandPrimary
                )
            }
        }

        Surface(
            onClick = onOpenWidgets,
            color = HoYoColors.Surface,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.border(1.dp, HoYoColors.Border, RoundedCornerShape(16.dp))
        ) {
            Box(
                modifier = Modifier.padding(12.dp),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.Widgets,
                    contentDescription = "ウィジェット追加",
                    tint = HoYoColors.TextSecondary,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

@Composable
private fun GameStatusCard(
    item: DashboardItem,
    nowMs: Long,
    onClick: () -> Unit
) {
    val liveItem = remember(item, nowMs) { item.estimatedAt(nowMs) }
    val game = liveItem.role.game
    val note = liveItem.note
    val theme = game.visualTheme()

    val isFull = note != null && note.resource.maximum > 0 && note.resource.current >= note.resource.maximum
    val isNearFull = note != null && !isFull && note.resource.fraction >= 0.85f
    val barStart = when {
        isFull -> HoYoColors.Danger
        isNearFull -> HoYoColors.Warning
        else -> theme.accent
    }
    val barEnd = when {
        isFull -> Color(0xFFFB7185)
        isNearFull -> Color(0xFFF59E0B)
        else -> theme.accentSecondary
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(HoYoColors.Surface)
            .background(
                Brush.verticalGradient(
                    colors = listOf(theme.cardTint, Color.Transparent),
                    endY = 260f
                )
            )
            .border(
                width = 1.dp,
                color = if (isFull) HoYoColors.Danger.copy(alpha = 0.45f) else HoYoColors.Border,
                shape = RoundedCornerShape(24.dp)
            )
            .clickable(onClick = onClick)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Card Header
            Row(verticalAlignment = Alignment.CenterVertically) {
                GameBadgeIcon(game = game, size = 42.dp)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = game.label,
                            style = MaterialTheme.typography.titleLarge,
                            color = HoYoColors.TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "${liveItem.role.nickname} · ${liveItem.role.uid}",
                            style = MaterialTheme.typography.bodySmall,
                            color = HoYoColors.TextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        StatusPill(
                            text = liveItem.role.serverLabel,
                            textColor = theme.accent,
                            backgroundColor = theme.badgeBg
                        )
                    }
                }
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                    contentDescription = "詳細を見る",
                    tint = HoYoColors.TextMuted,
                    modifier = Modifier.size(22.dp)
                )
            }

            if (note == null) {
                if (liveItem.isRefreshing) {
                    LinearProgressIndicator(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(4.dp)
                            .clip(CircleShape),
                        color = theme.accent,
                        trackColor = Color.White.copy(alpha = 0.08f)
                    )
                    Text(
                        "リアルタイム情報を読み込み中...",
                        style = MaterialTheme.typography.bodySmall,
                        color = HoYoColors.TextSecondary
                    )
                } else {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ErrorOutline,
                            contentDescription = null,
                            tint = HoYoColors.Danger,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = liveItem.error ?: "リアルタイム情報を取得できませんでした",
                            style = MaterialTheme.typography.bodySmall,
                            color = HoYoColors.Danger
                        )
                    }
                }
            } else {
                // Hero Resource Section
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.Bottom
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = game.resource,
                                style = MaterialTheme.typography.labelMedium,
                                color = HoYoColors.TextSecondary
                            )
                            Row(verticalAlignment = Alignment.Bottom) {
                                Text(
                                    text = note.resource.current.toString(),
                                    fontSize = 32.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = when {
                                        isFull -> HoYoColors.Danger
                                        isNearFull -> HoYoColors.Warning
                                        else -> HoYoColors.TextPrimary
                                    },
                                    letterSpacing = (-0.5).sp
                                )
                                Text(
                                    text = " / ${note.resource.maximum}",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = HoYoColors.TextSecondary,
                                    modifier = Modifier.padding(bottom = 4.dp)
                                )
                            }
                        }

                        // Recovery ETA Pill
                        val remaining = note.secondsUntilFull
                        if (remaining != null) {
                            Column(horizontalAlignment = Alignment.End) {
                                if (isFull || remaining <= 0L) {
                                    StatusPill(
                                        text = "満タン!",
                                        textColor = HoYoColors.Danger,
                                        backgroundColor = HoYoColors.DangerBg
                                    )
                                } else {
                                    val fullAt = note.fullAtEpochMs(nowMs)
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Schedule,
                                            contentDescription = null,
                                            tint = if (isNearFull) HoYoColors.Warning else theme.accent,
                                            modifier = Modifier.size(14.dp)
                                        )
                                        Text(
                                            text = "残り ${TimeFormatters.formatRemainingDuration(remaining)}",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = if (isNearFull) HoYoColors.Warning else HoYoColors.TextPrimary
                                        )
                                    }
                                    if (fullAt != null) {
                                        Text(
                                            text = "${TimeFormatters.formatFullClockTime(fullAt, nowMs)} 満タン",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = HoYoColors.TextSecondary
                                        )
                                    }
                                }
                            }
                        }
                    }

                    GradientProgressBar(
                        fraction = note.resource.fraction,
                        startColor = barStart,
                        endColor = barEnd,
                        height = 9.dp
                    )
                }

                // Daily + Detail Grid Chips
                val metricItems = buildList {
                    note.daily?.let { d ->
                        val statusText = when {
                            note.dailyCompleted == true -> "${d.current}/${d.maximum} 完了"
                            else -> "${d.current}/${d.maximum}"
                        }
                        add(Triple("デイリー", statusText, note.dailyCompleted == true))
                    }
                    note.details.take(3).forEach { detail ->
                        val positive = detail.value == "完了" || detail.value == "使用可能" || detail.value == "決算可能"
                        add(Triple(detail.name, detail.value, positive))
                    }
                }

                if (metricItems.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        metricItems.chunked(2).forEach { rowItems ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                rowItems.forEach { (label, value, highlight) ->
                                    MetricChipTile(
                                        label = label,
                                        value = value,
                                        highlight = highlight,
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                                if (rowItems.size == 1) {
                                    Spacer(Modifier.weight(1f))
                                }
                            }
                        }
                    }
                }

                if (liveItem.error != null) {
                    Text(
                        text = "キャッシュ表示中（最新取得エラー: ${liveItem.error}）",
                        style = MaterialTheme.typography.labelSmall,
                        color = HoYoColors.Warning
                    )
                }
            }
        }
    }
}

@Composable
private fun MetricChipTile(
    label: String,
    value: String,
    highlight: Boolean,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(Color.White.copy(alpha = 0.045f))
            .border(
                1.dp,
                if (highlight) HoYoColors.Success.copy(alpha = 0.3f) else HoYoColors.Border,
                RoundedCornerShape(14.dp)
            )
            .padding(horizontal = 12.dp, vertical = 9.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = HoYoColors.TextSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold,
            color = if (highlight) HoYoColors.Success else HoYoColors.TextPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun ErrorBanner(message: String, onRetry: () -> Unit) {
    Surface(
        color = HoYoColors.DangerBg,
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, HoYoColors.Danger.copy(alpha = 0.4f), RoundedCornerShape(16.dp))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Rounded.ErrorOutline,
                contentDescription = null,
                tint = HoYoColors.Danger,
                modifier = Modifier.size(20.dp)
            )
            Spacer(Modifier.width(10.dp))
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall,
                color = HoYoColors.TextPrimary,
                modifier = Modifier.weight(1f)
            )
            TextButton(onClick = onRetry) {
                Text("再試行", color = HoYoColors.Danger)
            }
        }
    }
}

@Composable
private fun CheckInResultBanner(message: String, onDismiss: () -> Unit) {
    Surface(
        color = HoYoColors.SuccessBg,
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, HoYoColors.Success.copy(alpha = 0.35f), RoundedCornerShape(16.dp))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Rounded.CardGiftcard,
                contentDescription = null,
                tint = HoYoColors.Success,
                modifier = Modifier.size(18.dp)
            )
            Spacer(Modifier.width(10.dp))
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall,
                color = HoYoColors.TextPrimary,
                modifier = Modifier.weight(1f)
            )
            TextButton(onClick = onDismiss) {
                Text("閉じる", color = HoYoColors.Success)
            }
        }
    }
}

@Composable
private fun EmptyAccountsCard(onRefresh: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(HoYoColors.Surface)
            .border(1.dp, HoYoColors.Border, RoundedCornerShape(24.dp))
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Icon(
            imageVector = Icons.Rounded.ErrorOutline,
            contentDescription = null,
            tint = HoYoColors.TextSecondary,
            modifier = Modifier.size(40.dp)
        )
        Text(
            "紐付いたゲームアカウントが見つかりませんでした",
            style = MaterialTheme.typography.titleMedium,
            color = HoYoColors.TextPrimary
        )
        Text(
            "HoYoLABで原神・崩壊：スターレイル・ゼンレスゾーンゼロの戦績が公開されているか確認してください。",
            style = MaterialTheme.typography.bodySmall,
            color = HoYoColors.TextSecondary
        )
        OutlinedButton(onClick = onRefresh) { Text("再読み込み") }
    }
}

@Composable
private fun UnlinkedWelcomeContent(
    onLoginClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 20.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
            Spacer(Modifier.height(12.dp))
            Box(
                modifier = Modifier
                    .size(64.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .background(
                        Brush.linearGradient(
                            listOf(HoYoColors.BrandPrimary, HoYoColors.BrandSecondary)
                        )
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.AutoAwesome,
                    contentDescription = null,
                    tint = Color(0xFF0A1229),
                    modifier = Modifier.size(34.dp)
                )
            }
            Text(
                text = "HoYoverse ゲームの\nリアルタイムを一目で。",
                style = MaterialTheme.typography.headlineMedium,
                color = HoYoColors.TextPrimary
            )
            Text(
                text = "原神・崩壊：スターレイル・ゼンレスゾーンゼロの樹脂・開拓力・バッテリーとデイリー進捗をまとめて管理できます。",
                style = MaterialTheme.typography.bodyMedium,
                color = HoYoColors.TextSecondary
            )

            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                FeatureRow(
                    icon = Icons.Rounded.Speed,
                    title = "高速ローカルキャッシュ＆予測回復",
                    subtitle = "起動した瞬間に現在の推定残量を表示し、バックグラウンドで最新同期"
                )
                FeatureRow(
                    icon = Icons.Rounded.Widgets,
                    title = "ホーム画面ウィジェット対応",
                    subtitle = "全ゲーム一覧ウィジェット＆個別ゲームウィジェットを配置可能"
                )
                FeatureRow(
                    icon = Icons.Rounded.Security,
                    title = "端末内暗号化ストレージ",
                    subtitle = "CookieはAndroid Keystore（AES-GCM）で端末内のみに安全保存"
                )
            }
        }

        Button(
            onClick = onLoginClick,
            modifier = Modifier
                .fillMaxWidth()
                .height(54.dp),
            shape = RoundedCornerShape(16.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = HoYoColors.BrandPrimary,
                contentColor = Color(0xFF0A1229)
            )
        ) {
            Icon(Icons.AutoMirrored.Rounded.Login, contentDescription = null, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
            Text("HoYoLAB にログインして連携", fontWeight = FontWeight.Bold, fontSize = 15.sp)
        }
    }
}

@Composable
private fun FeatureRow(icon: ImageVector, title: String, subtitle: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(HoYoColors.Surface)
            .border(1.dp, HoYoColors.Border, RoundedCornerShape(16.dp))
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(RoundedCornerShape(11.dp))
                .background(HoYoColors.BrandPrimary.copy(alpha = 0.14f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, contentDescription = null, tint = HoYoColors.BrandPrimary, modifier = Modifier.size(20.dp))
        }
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = HoYoColors.TextPrimary)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = HoYoColors.TextSecondary)
        }
    }
}

@Composable
private fun SheetActionRow(
    icon: ImageVector,
    tint: Color,
    title: String,
    subtitle: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(HoYoColors.SurfaceElevated)
            .clickable(onClick = onClick)
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(tint.copy(alpha = 0.16f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(22.dp))
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = HoYoColors.TextPrimary)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = HoYoColors.TextSecondary)
        }
        Icon(
            Icons.AutoMirrored.Rounded.KeyboardArrowRight,
            contentDescription = null,
            tint = HoYoColors.TextMuted
        )
    }
}
