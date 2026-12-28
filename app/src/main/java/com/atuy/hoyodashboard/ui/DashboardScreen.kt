package com.atuy.hoyodashboard.ui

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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ContainedLoadingIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MediumTopAppBar
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SheetValue
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.material3.rememberBottomSheetState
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.atuy.hoyodashboard.api.DashboardItem
import com.atuy.hoyodashboard.data.DashboardState
import com.atuy.hoyodashboard.ui.theme.tonalRole
import kotlinx.coroutines.delay

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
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
    val snackbarHostState = remember { SnackbarHostState() }
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    val pullState = rememberPullToRefreshState()

    LaunchedEffect(state.linked) {
        while (state.linked) {
            delay(30_000L)
            nowMs = System.currentTimeMillis()
        }
    }
    LaunchedEffect(state.lastUpdatedEpochMs) {
        nowMs = System.currentTimeMillis()
    }
    LaunchedEffect(state.checkInMessage) {
        val msg = state.checkInMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        onDismissCheckInMessage()
    }

    Scaffold(
        modifier = Modifier
            .fillMaxSize()
            .nestedScroll(scrollBehavior.nestedScrollConnection),
        containerColor = MaterialTheme.colorScheme.surface,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            MediumTopAppBar(
                title = {
                    Column {
                        Text(
                            text = "HoYoDashboard",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (state.linked) {
                            val subtitle = if (state.isRefreshing) {
                                "同期中..."
                            } else {
                                TimeFormatters.formatRelativeUpdated(state.lastUpdatedEpochMs, nowMs)
                            }
                            Text(
                                text = subtitle,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                },
                actions = {
                    if (state.linked) {
                        IconButton(onClick = onRefresh, enabled = !state.isRefreshing) {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = "更新"
                            )
                        }
                    }
                    IconButton(onClick = { showMenuSheet = true }) {
                        Icon(
                            imageVector = Icons.Rounded.MoreVert,
                            contentDescription = "設定とウィジェット"
                        )
                    }
                },
                scrollBehavior = scrollBehavior
            )
        }
    ) { innerPadding ->
        if (!state.linked) {
            UnlinkedWelcomeContent(
                onLoginClick = onLoginClick,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            )
        } else {
            PullToRefreshBox(
                isRefreshing = state.isRefreshing && state.items.isNotEmpty(),
                onRefresh = onRefresh,
                state = pullState,
                indicator = {
                    PullToRefreshDefaults.LoadingIndicator(
                        state = pullState,
                        isRefreshing = state.isRefreshing && state.items.isNotEmpty(),
                        modifier = Modifier.align(Alignment.TopCenter)
                    )
                },
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (state.isInitialLoad && state.items.isEmpty()) {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            ContainedLoadingIndicator()
                            Text(
                                text = "ゲーム情報を読み込み中...",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        if (state.error != null) {
                            item(key = "error_banner") {
                                ErrorCard(message = state.error, onRetry = onRefresh)
                            }
                        }

                        if (state.items.isEmpty() && !state.isRefreshing) {
                            item(key = "empty_accounts") {
                                EmptyAccountsCard(onRefresh = onRefresh)
                            }
                        } else {
                            item(key = "overview_bar") {
                                OverviewActionBar(
                                    items = state.items,
                                    nowMs = nowMs,
                                    isCheckingIn = state.isCheckingIn,
                                    onClaimDailyRewards = onClaimDailyRewards,
                                    onOpenWidgets = { showMenuSheet = true }
                                )
                            }

                            items(
                                items = state.items,
                                key = { "${it.role.game.name}_${it.role.uid}_${it.role.region.name}" }
                            ) { item ->
                                GameStatusCard(
                                    item = item,
                                    nowMs = nowMs,
                                    onClick = { onSelectItem(item) }
                                )
                            }

                            item(key = "bottom_spacer") {
                                Spacer(Modifier.height(16.dp))
                            }
                        }
                    }
                }
            }
        }
    }

    if (showMenuSheet) {
        val sheetState = rememberBottomSheetState(
            initialValue = SheetValue.Hidden,
            enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded)
        )
        ModalBottomSheet(
            onDismissRequest = { showMenuSheet = false },
            sheetState = sheetState
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = "ウィジェットと設定",
                    style = MaterialTheme.typography.titleLargeEmphasized,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp)
                )

                val topShape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp, bottomStart = 6.dp, bottomEnd = 6.dp)
                val bottomShape = RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp, bottomStart = 20.dp, bottomEnd = 20.dp)
                val singleShape = RoundedCornerShape(20.dp)

                SheetListItem(
                    icon = Icons.Rounded.Widgets,
                    title = "全ゲーム総合ウィジェットを追加",
                    subtitle = if (canPinWidget) "ホーム画面に全ゲームの状況を一覧表示" else "ホーム画面長押し > ウィジェットから追加",
                    shape = topShape,
                    onClick = {
                        showMenuSheet = false
                        onPinAllGamesWidget()
                    }
                )
                SheetListItem(
                    icon = Icons.Rounded.AutoAwesome,
                    title = "個別ゲームウィジェットを追加",
                    subtitle = if (canPinWidget) "選んだ1タイトルを大きく表示" else "ホーム画面長押し > ウィジェットから追加",
                    shape = bottomShape,
                    onClick = {
                        showMenuSheet = false
                        onPinSingleGameWidget()
                    }
                )

                if (state.linked) {
                    Spacer(Modifier.height(8.dp))
                    SheetListItem(
                        icon = Icons.AutoMirrored.Rounded.Logout,
                        title = "HoYoLAB連携を解除",
                        subtitle = "保存されたCookieとローカルキャッシュを削除",
                        shape = singleShape,
                        isDestructive = true,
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

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun OverviewActionBar(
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

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Surface(
            color = if (nearCapCount > 0) {
                MaterialTheme.colorScheme.errorContainer
            } else {
                MaterialTheme.colorScheme.secondaryContainer
            },
            contentColor = if (nearCapCount > 0) {
                MaterialTheme.colorScheme.onErrorContainer
            } else {
                MaterialTheme.colorScheme.onSecondaryContainer
            },
            shape = MaterialTheme.shapes.large,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Icon(
                    imageVector = if (nearCapCount > 0) Icons.Rounded.WarningAmber else Icons.Rounded.CheckCircle,
                    contentDescription = null,
                    modifier = Modifier.size(22.dp)
                )
                Column(Modifier.weight(1f)) {
                    Text(
                        text = if (nearCapCount > 0) "${nearCapCount}件が満タン間近です" else "デイリー進捗 $completedDailies / $totalWithNotes",
                        style = MaterialTheme.typography.titleSmallEmphasized
                    )
                    Text(
                        text = if (nearCapCount > 0) "デイリー完了 $completedDailies / $totalWithNotes" else "スタミナに余裕があります",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FilledTonalButton(
                onClick = onClaimDailyRewards,
                enabled = !isCheckingIn,
                modifier = Modifier.weight(1f)
            ) {
                if (isCheckingIn) {
                    LoadingIndicator(modifier = Modifier.size(18.dp))
                } else {
                    Icon(Icons.Rounded.CardGiftcard, contentDescription = null, modifier = Modifier.size(18.dp))
                }
                Spacer(Modifier.width(8.dp))
                Text("ログイン報酬を受取")
            }
            OutlinedButton(onClick = onOpenWidgets) {
                Icon(Icons.Rounded.Widgets, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("ウィジェット")
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun GameStatusCard(
    item: DashboardItem,
    nowMs: Long,
    onClick: () -> Unit
) {
    val liveItem = remember(item, nowMs) { item.estimatedAt(nowMs) }
    val game = liveItem.role.game
    val note = liveItem.note
    val roleColors = game.tonalRole()

    val isFull = note != null && note.resource.maximum > 0 && note.resource.current >= note.resource.maximum
    val isNearFull = note != null && !isFull && note.resource.fraction >= 0.85f

    Card(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.extraLarge,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Header
            Row(verticalAlignment = Alignment.CenterVertically) {
                GameAvatarBadge(game = game, size = 44.dp)
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        text = game.label,
                        style = MaterialTheme.typography.titleLargeEmphasized,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${liveItem.role.nickname} · ${liveItem.role.uid} · ${liveItem.role.serverLabel}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                    contentDescription = "詳細を見る",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            if (note == null) {
                if (liveItem.isRefreshing) {
                    LinearWavyProgressIndicator(
                        modifier = Modifier.fillMaxWidth(),
                        color = roleColors.accent
                    )
                    Text(
                        text = "リアルタイム情報を読み込み中...",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ErrorOutline,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = liveItem.error ?: "リアルタイム情報を取得できませんでした",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }
            } else {
                // Hero Resource Metric (One emphasized anchor per card)
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.Bottom
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = game.resource,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Row(verticalAlignment = Alignment.Bottom) {
                                Text(
                                    text = note.resource.current.toString(),
                                    style = MaterialTheme.typography.displaySmallEmphasized,
                                    color = if (isFull) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = " / ${note.resource.maximum}",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(bottom = 5.dp)
                                )
                            }
                        }

                        val remaining = note.secondsUntilFull
                        if (remaining != null) {
                            Column(horizontalAlignment = Alignment.End) {
                                if (isFull || remaining <= 0L) {
                                    TonalStatusLabel(
                                        text = "満タン",
                                        containerColor = MaterialTheme.colorScheme.errorContainer,
                                        contentColor = MaterialTheme.colorScheme.onErrorContainer
                                    )
                                } else {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Schedule,
                                            contentDescription = null,
                                            tint = if (isNearFull) MaterialTheme.colorScheme.error else roleColors.accent,
                                            modifier = Modifier.size(15.dp)
                                        )
                                        Text(
                                            text = "残り ${TimeFormatters.formatRemainingDuration(remaining)}",
                                            style = MaterialTheme.typography.labelLargeEmphasized,
                                            color = if (isNearFull) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                    note.fullAtEpochMs(nowMs)?.let { fullAt ->
                                        Text(
                                            text = "${TimeFormatters.formatFullClockTime(fullAt, nowMs)} 満タン",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                    }

                    ExpressiveResourceProgress(
                        fraction = note.resource.fraction,
                        color = if (isFull || isNearFull) MaterialTheme.colorScheme.error else roleColors.accent,
                        trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                        isComplete = isFull
                    )
                }

                // Tonal 2-column metrics grid
                val metricItems = buildList {
                    note.daily?.let { d ->
                        val statusText = if (note.dailyCompleted == true) "${d.current}/${d.maximum} 完了" else "${d.current}/${d.maximum}"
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
                                    MetricTile(
                                        label = label,
                                        value = value,
                                        highlight = highlight,
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                                if (rowItems.size == 1) Spacer(Modifier.weight(1f))
                            }
                        }
                    }
                }

                if (liveItem.error != null) {
                    Text(
                        text = "キャッシュ表示中（最新取得エラー: ${liveItem.error}）",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        }
    }
}

@Composable
private fun MetricTile(
    label: String,
    value: String,
    highlight: Boolean,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = MaterialTheme.shapes.medium,
        color = if (highlight) {
            MaterialTheme.colorScheme.secondaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceContainer
        },
        contentColor = if (highlight) {
            MaterialTheme.colorScheme.onSecondaryContainer
        } else {
            MaterialTheme.colorScheme.onSurface
        }
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = if (highlight) {
                    MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.8f)
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = value,
                style = MaterialTheme.typography.titleSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun ErrorCard(message: String, onRetry: () -> Unit) {
    Surface(
        color = MaterialTheme.colorScheme.errorContainer,
        contentColor = MaterialTheme.colorScheme.onErrorContainer,
        shape = MaterialTheme.shapes.large,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Rounded.ErrorOutline, contentDescription = null, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(12.dp))
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f)
            )
            TextButton(onClick = onRetry) {
                Text("再試行", color = MaterialTheme.colorScheme.onErrorContainer)
            }
        }
    }
}

@Composable
private fun EmptyAccountsCard(onRefresh: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.extraLarge,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.ErrorOutline,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(36.dp)
            )
            Text(
                text = "紐付いたゲームアカウントが見つかりませんでした",
                style = MaterialTheme.typography.titleMedium
            )
            Text(
                text = "HoYoLABまたは米游社で戦績が公開されているか確認してください。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            OutlinedButton(onClick = onRefresh) { Text("再読み込み") }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun UnlinkedWelcomeContent(
    onLoginClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Surface(
                modifier = Modifier.size(64.dp),
                shape = MaterialTheme.shapes.extraLarge,
                color = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Rounded.AutoAwesome,
                        contentDescription = null,
                        modifier = Modifier.size(32.dp)
                    )
                }
            }
            Text(
                text = "HoYoverse ゲームの\nリアルタイムを一目で。",
                style = MaterialTheme.typography.headlineMediumEmphasized,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = "原神・崩壊：スターレイル・ゼンレスゾーンゼロ・崩壊3rdの樹脂や開拓力、デイリー、ガチャ履歴をまとめて確認できます。",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Spacer(Modifier.height(4.dp))

            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                WelcomeFeatureItem(
                    icon = Icons.Rounded.Speed,
                    title = "キャッシュ＆リアルタイム回復推定",
                    subtitle = "起動直後に推定残量を表示し、バックグラウンドで最新同期",
                    shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp, bottomStart = 6.dp, bottomEnd = 6.dp)
                )
                WelcomeFeatureItem(
                    icon = Icons.Rounded.Widgets,
                    title = "ホーム画面ウィジェット対応",
                    subtitle = "Dynamic Color 対応の全ゲーム一覧＆個別ゲームウィジェット",
                    shape = RoundedCornerShape(6.dp)
                )
                WelcomeFeatureItem(
                    icon = Icons.Rounded.Security,
                    title = "端末内暗号化ストレージ",
                    subtitle = "CookieはAndroid Keystore（AES-GCM）で端末内のみに保存",
                    shape = RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp, bottomStart = 20.dp, bottomEnd = 20.dp)
                )
            }
        }

        Spacer(Modifier.height(24.dp))

        Button(
            onClick = onLoginClick,
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp),
            shape = MaterialTheme.shapes.extraLarge
        ) {
            Icon(Icons.AutoMirrored.Rounded.Login, contentDescription = null, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
            Text(
                text = "HoYoLAB / 米游社 にログイン",
                style = MaterialTheme.typography.labelLargeEmphasized
            )
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun WelcomeFeatureItem(
    icon: ImageVector,
    title: String,
    subtitle: String,
    shape: RoundedCornerShape
) {
    ListItem(
        modifier = Modifier.clip(shape),
        colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        leadingContent = {
            Surface(
                modifier = Modifier.size(40.dp),
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.secondaryContainer,
                contentColor = MaterialTheme.colorScheme.onSecondaryContainer
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(icon, contentDescription = null, modifier = Modifier.size(20.dp))
                }
            }
        },
        supportingContent = { Text(subtitle, style = MaterialTheme.typography.bodySmall) }
    ) {
        Text(title, style = MaterialTheme.typography.titleSmall)
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun SheetListItem(
    icon: ImageVector,
    title: String,
    subtitle: String,
    shape: RoundedCornerShape,
    isDestructive: Boolean = false,
    onClick: () -> Unit
) {
    ListItem(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        shapes = ListItemDefaults.shapes(shape = shape),
        colors = ListItemDefaults.colors(
            containerColor = if (isDestructive) {
                MaterialTheme.colorScheme.errorContainer
            } else {
                MaterialTheme.colorScheme.surfaceContainerLow
            },
            contentColor = if (isDestructive) {
                MaterialTheme.colorScheme.onErrorContainer
            } else {
                MaterialTheme.colorScheme.onSurface
            },
            supportingContentColor = if (isDestructive) {
                MaterialTheme.colorScheme.onErrorContainer
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
            leadingContentColor = if (isDestructive) {
                MaterialTheme.colorScheme.onErrorContainer
            } else {
                MaterialTheme.colorScheme.primary
            }
        ),
        leadingContent = { Icon(icon, contentDescription = null) },
        supportingContent = { Text(subtitle) },
        trailingContent = {
            if (!isDestructive) {
                Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null)
            }
        }
    ) {
        Text(title)
    }
}
