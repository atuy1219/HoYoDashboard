package com.atuy.hoyodashboard

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRowDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.atuy.hoyodashboard.api.ApiAccount
import com.atuy.hoyodashboard.api.ApiGame
import com.atuy.hoyodashboard.api.ApiRegion
import com.atuy.hoyodashboard.api.CharacterPreview
import com.atuy.hoyodashboard.api.CheckInStatus
import com.atuy.hoyodashboard.api.DailyNote
import com.atuy.hoyodashboard.api.DashboardItem
import com.atuy.hoyodashboard.api.DiarySummary
import com.atuy.hoyodashboard.api.Game
import com.atuy.hoyodashboard.api.GameProfile
import com.atuy.hoyodashboard.api.GenshinProfile
import com.atuy.hoyodashboard.api.HonkaiProfile
import com.atuy.hoyodashboard.api.RewardItem
import com.atuy.hoyodashboard.api.StarRailProfile
import com.atuy.hoyodashboard.api.TransactionItem
import com.atuy.hoyodashboard.api.UpstreamActionDefinition
import com.atuy.hoyodashboard.api.UpstreamActions
import com.atuy.hoyodashboard.api.UpstreamFeatureClient
import com.atuy.hoyodashboard.api.ZzzProfile
import com.atuy.hoyodashboard.api.japaneseApiError
import com.atuy.hoyodashboard.data.DashboardRepository
import com.atuy.hoyodashboard.ui.ExpressiveResourceProgress
import com.atuy.hoyodashboard.ui.GachaTabContent
import com.atuy.hoyodashboard.ui.GameAvatarBadge
import com.atuy.hoyodashboard.ui.TimeFormatters
import com.atuy.hoyodashboard.ui.TonalStatusLabel
import com.atuy.hoyodashboard.ui.theme.tonalRole
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

private enum class DetailTab(val label: String) {
    OVERVIEW("概要"),
    CHARACTERS("キャラクター"),
    BATTLE("戦績"),
    GACHA("ガチャ"),
    DIARY("月次記録"),
    ACTIONS("チェックイン・操作"),
    CALCULATOR("育成計算"),
    FEATURES("その他")
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun GameDetailScreen(
    item: DashboardItem,
    isRefreshing: Boolean = false,
    onBack: () -> Unit,
    onRefresh: () -> Unit
) {
    BackHandler(onBack = onBack)

    val context = LocalContext.current
    val api = DashboardRepository.upstreamClient
    val account = remember(item.role) { ApiAccount.from(item.role) }
    val features = remember(item.role) {
        UpstreamFeatureClient(api, { SecureCookieStore.read(context).orEmpty() }, account)
    }
    val actions = DashboardRepository.upstreamActions
    val tabs = remember(item.role.game) { tabsFor(item.role.game) }
    val role = item.role.game.tonalRole()

    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(30_000L)
            nowMs = System.currentTimeMillis()
        }
    }
    val liveItem = remember(item, nowMs) { item.estimatedAt(nowMs) }

    var selectedIndex by remember(item.role) { mutableIntStateOf(0) }
    var refreshToken by remember(item.role) { mutableIntStateOf(0) }
    var profile by remember(item.role) { mutableStateOf<GameProfile?>(null) }
    var characters by remember(item.role) { mutableStateOf<List<CharacterPreview>?>(null) }
    var characterDetails by remember(item.role) { mutableStateOf<Map<Int, JSONObject>>(emptyMap()) }
    var diary by remember(item.role) { mutableStateOf<DiarySummary?>(null) }
    var diaryMonth by remember(item.role) { mutableStateOf<String?>(null) }
    var diaryEntries by remember(item.role) { mutableStateOf<List<JSONObject>?>(null) }
    var diaryLimit by remember(item.role) { mutableIntStateOf(0) }
    var diaryCurrency by remember(item.role) { mutableIntStateOf(1) }
    var showTransactions by remember(item.role) { mutableStateOf(false) }
    var transactions by remember(item.role) { mutableStateOf<List<TransactionItem>?>(null) }
    var activeLoading by remember(item.role) { mutableStateOf(false) }
    var activeError by remember(item.role) { mutableStateOf<String?>(null) }

    val activeTab = tabs.getOrElse(selectedIndex) { tabs.first() }

    LaunchedEffect(item.role, activeTab, refreshToken, diaryMonth, diaryCurrency, showTransactions, diaryLimit) {
        activeLoading = activeTab in setOf(
            DetailTab.OVERVIEW, DetailTab.CHARACTERS, DetailTab.DIARY
        )
        activeError = null
        if (!activeLoading) return@LaunchedEffect
        try {
            when (activeTab) {
                DetailTab.OVERVIEW -> {
                    if (item.role.game != Game.TOT && profile == null) {
                        profile = features.profileSummary()
                    }
                }
                DetailTab.CHARACTERS -> {
                    if (characters == null) characters = features.characters()
                }
                DetailTab.DIARY -> {
                    if (showTransactions) {
                        if (transactions == null) transactions = features.transactionHistory(limit = 100)
                    } else {
                        if (diary == null) diary = features.monthlyDiary(diaryMonth)
                        val month = diaryMonth ?: diary?.month
                        if (month != null && diaryLimit > 0 && diaryEntries == null) {
                            diaryEntries = features.monthlyDiaryEntries(month, diaryCurrency, diaryLimit)
                        }
                    }
                }
                DetailTab.GACHA, DetailTab.BATTLE, DetailTab.ACTIONS, DetailTab.CALCULATOR, DetailTab.FEATURES -> Unit
            }
        } catch (exception: CancellationException) {
            throw exception
        } catch (exception: Exception) {
            activeError = japaneseApiError(exception)
        } finally {
            activeLoading = false
        }
    }

    val busy = activeLoading || isRefreshing

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.surface,
        topBar = {
            Column {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.surface
                    ),
                    navigationIcon = {
                        IconButton(onClick = onBack) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = "戻る"
                            )
                        }
                    },
                    title = {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            GameAvatarBadge(game = liveItem.role.game, size = 36.dp)
                            Column {
                                Text(
                                    text = liveItem.role.game.label,
                                    style = MaterialTheme.typography.titleLargeEmphasized,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                    modifier = Modifier.clickable {
                                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                        cm?.setPrimaryClip(ClipData.newPlainText("UID", liveItem.role.uid))
                                        Toast.makeText(
                                            context,
                                            "UID (${liveItem.role.uid}) をコピーしました",
                                            Toast.LENGTH_SHORT
                                        ).show()
                                    }
                                ) {
                                    Text(
                                        text = "${liveItem.role.nickname} · ${liveItem.role.uid}",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Icon(
                                        imageVector = Icons.Rounded.ContentCopy,
                                        contentDescription = "UIDをコピー",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(13.dp)
                                    )
                                }
                            }
                        }
                    },
                    actions = {
                        IconButton(
                            onClick = {
                                when (activeTab) {
                                    DetailTab.OVERVIEW -> {
                                        profile = null
                                        onRefresh()
                                    }
                                    DetailTab.CHARACTERS -> {
                                        characters = null
                                        characterDetails = emptyMap()
                                    }
                                    DetailTab.DIARY -> if (showTransactions) transactions = null else {
                                        diary = null
                                        diaryEntries = null
                                    }
                                    DetailTab.GACHA -> Unit
                                    else -> onRefresh()
                                }
                                refreshToken++
                            },
                            enabled = !busy
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = "更新"
                            )
                        }
                    }
                )

                PrimaryScrollableTabRow(
                    selectedTabIndex = selectedIndex,
                    containerColor = MaterialTheme.colorScheme.surface,
                    contentColor = role.accent,
                    edgePadding = 16.dp,
                    indicator = {
                        TabRowDefaults.PrimaryIndicator(
                            modifier = Modifier.tabIndicatorOffset(selectedIndex, matchContentSize = false),
                            color = role.accent
                        )
                    }
                ) {
                    tabs.forEachIndexed { index, tab ->
                        Tab(
                            selected = selectedIndex == index,
                            onClick = { selectedIndex = index },
                            selectedContentColor = role.accent,
                            unselectedContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            text = {
                                Text(
                                    text = tab.label,
                                    style = if (selectedIndex == index) {
                                        MaterialTheme.typography.titleSmallEmphasized
                                    } else {
                                        MaterialTheme.typography.titleSmall
                                    }
                                )
                            }
                        )
                    }
                }

                if (busy) {
                    LinearWavyProgressIndicator(
                        modifier = Modifier.fillMaxWidth(),
                        color = role.accent,
                        trackColor = MaterialTheme.colorScheme.surfaceContainerHighest
                    )
                }
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            activeError?.let { errorMsg ->
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    shape = MaterialTheme.shapes.large,
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.errorContainer,
                        contentColor = MaterialTheme.colorScheme.onErrorContainer
                    )
                ) {
                    Text(
                        text = errorMsg,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
                    )
                }
            }

            if (activeTab == DetailTab.GACHA) {
                key(refreshToken) {
                    GachaTabContent(
                        role = liveItem.role,
                        modifier = Modifier.weight(1f)
                    )
                }
            } else {
                Column(
                    Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    when (activeTab) {
                        DetailTab.OVERVIEW -> {
                            NoteOverview(liveItem.note, liveItem.error, liveItem.role.game, nowMs)
                            profile?.let { ProfileSummary(it, liveItem.role.nickname, liveItem.role.level) }
                            if (liveItem.role.game == Game.TOT) {
                                InfoCard("未定事件簿", "このゲームには戦績のプロフィール機能がありません。")
                            }
                        }
                        DetailTab.CHARACTERS -> {
                            val rows = characters
                            if (rows != null) CharacterList(rows, features, characterDetails) { id, detail ->
                                characterDetails = characterDetails + (id to detail)
                            }
                        }
                        DetailTab.BATTLE -> key(refreshToken) { FeatureDirectory(features, "戦闘記録") }
                        DetailTab.GACHA -> Unit
                        DetailTab.DIARY -> {
                            if (account.game == ApiGame.GENSHIN && account.region == ApiRegion.OVERSEAS) {
                                TextButton(onClick = { showTransactions = !showTransactions }) {
                                    Text(if (showTransactions) "月次記録を見る" else "ゲーム内取引履歴を見る")
                                }
                            }
                            if (showTransactions) {
                                transactions?.let { TransactionPanel(it) }
                            } else {
                                DiaryControls(account.game, diary, diaryMonth, diaryCurrency, onMonth = {
                                    diaryMonth = it
                                    diary = null
                                    diaryEntries = null
                                    diaryLimit = 0
                                }, onCurrency = {
                                    diaryCurrency = it
                                    diaryEntries = null
                                    diaryLimit = 0
                                })
                                diary?.let { DiaryPanel(it, diaryEntries) }
                                if (diary != null && !activeLoading && (diaryLimit == 0 || (diaryEntries?.size ?: 0) >= diaryLimit)) {
                                    TextButton(onClick = {
                                        diaryEntries = null
                                        diaryLimit = if (diaryLimit == 0) 100 else diaryLimit + 100
                                    }) { Text(if (diaryLimit == 0) "獲得明細を見る" else "さらに明細を取得") }
                                }
                            }
                        }
                        DetailTab.ACTIONS -> key(refreshToken) {
                            ActionPanel(
                                { SecureCookieStore.read(context).orEmpty() },
                                features,
                                actions
                            )
                        }
                        DetailTab.CALCULATOR -> key(refreshToken) { CalculatorScreen(features) }
                        DetailTab.FEATURES -> key(refreshToken) { FeatureDirectory(features) }
                    }
                }
            }
        }
    }
}

private fun tabsFor(game: Game): List<DetailTab> = when (game) {
    Game.GENSHIN -> listOf(
        DetailTab.OVERVIEW, DetailTab.GACHA, DetailTab.CHARACTERS, DetailTab.BATTLE,
        DetailTab.DIARY, DetailTab.CALCULATOR, DetailTab.ACTIONS, DetailTab.FEATURES
    )
    Game.STAR_RAIL, Game.ZZZ -> listOf(
        DetailTab.OVERVIEW, DetailTab.GACHA, DetailTab.CHARACTERS, DetailTab.BATTLE,
        DetailTab.DIARY, DetailTab.ACTIONS, DetailTab.FEATURES
    )
    Game.HONKAI -> listOf(
        DetailTab.OVERVIEW, DetailTab.CHARACTERS, DetailTab.BATTLE,
        DetailTab.ACTIONS, DetailTab.FEATURES
    )
    Game.TOT -> listOf(DetailTab.OVERVIEW, DetailTab.ACTIONS, DetailTab.FEATURES)
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun NoteOverview(note: DailyNote?, error: String?, game: Game, nowMs: Long) {
    if (note == null) {
        InfoCard("リアルタイム情報", error ?: "取得できませんでした")
        return
    }
    val role = game.tonalRole()
    val isFull = note.resource.maximum > 0 && note.resource.current >= note.resource.maximum
    val isNearFull = !isFull && note.resource.fraction >= 0.85f

    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Card(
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
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.Bottom
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = game.resource,
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(verticalAlignment = Alignment.Bottom) {
                            Text(
                                text = note.resource.current.toString(),
                                style = MaterialTheme.typography.displaySmallEmphasized,
                                color = when {
                                    isFull -> MaterialTheme.colorScheme.error
                                    isNearFull -> MaterialTheme.colorScheme.tertiary
                                    else -> MaterialTheme.colorScheme.onSurface
                                }
                            )
                            Text(
                                text = " / ${note.resource.maximum}",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(bottom = 6.dp)
                            )
                        }
                    }
                    note.secondsUntilFull?.let { seconds ->
                        Column(horizontalAlignment = Alignment.End) {
                            if (isFull || seconds <= 0L) {
                                TonalStatusLabel(
                                    text = "満タン",
                                    containerColor = MaterialTheme.colorScheme.errorContainer,
                                    contentColor = MaterialTheme.colorScheme.onErrorContainer
                                )
                            } else {
                                Text(
                                    text = "残り ${TimeFormatters.formatRemainingDuration(seconds)}",
                                    style = MaterialTheme.typography.titleMediumEmphasized,
                                    color = role.accent
                                )
                                note.fullAtEpochMs(nowMs)?.let { fullAt ->
                                    Text(
                                        text = "${TimeFormatters.formatFullClockTime(fullAt, nowMs)} 満タン",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }

                ExpressiveResourceProgress(
                    fraction = note.resource.fraction,
                    color = if (isFull) MaterialTheme.colorScheme.error else role.accent,
                    isComplete = isFull
                )

                HorizontalDivider()
                note.daily?.let { ValueRow("デイリー", "${it.current} / ${it.maximum}") }
                note.dailyCompleted?.let { ValueRow("デイリー報酬", if (it) "受取済み" else "未受取") }
                note.details.forEach { ValueRow(it.name, it.value) }
            }
        }

        val milestones = TimeFormatters.upcomingMilestones(
            current = note.resource.current,
            maximum = note.resource.maximum,
            secondsUntilFull = note.secondsUntilFull,
            recoverySecondsPerPoint = game.recoverySecondsPerPoint,
            nowEpochMs = nowMs
        )
        if (milestones.isNotEmpty()) {
            Card(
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
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Schedule,
                            contentDescription = null,
                            tint = role.accent,
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            text = "${game.resource}の回復予定",
                            style = MaterialTheme.typography.titleMediumEmphasized
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        milestones.forEach { (amount, epochMs) ->
                            Surface(
                                modifier = Modifier.weight(1f),
                                shape = MaterialTheme.shapes.large,
                                color = MaterialTheme.colorScheme.surfaceContainer
                            ) {
                                Column(
                                    modifier = Modifier.padding(vertical = 12.dp, horizontal = 6.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Text(
                                        text = amount.toString(),
                                        style = MaterialTheme.typography.titleMediumEmphasized,
                                        color = role.accent
                                    )
                                    Text(
                                        text = TimeFormatters.formatFullClockTime(epochMs, nowMs),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ProfileSummary(profile: GameProfile, nickname: String, level: Int) {
    SectionCard("プレイヤー情報") {
        ValueRow("名前", profile.nickname.ifBlank { nickname })
        ValueRow("レベル", (profile.level.takeIf { it > 0 } ?: level).toString())
        when (profile) {
            is GenshinProfile -> {
                ValueRow("アクティブ日数", profile.activeDays.toString())
                ValueRow("アチーブメント", profile.achievements.toString())
                ValueRow("キャラクター", profile.avatarCount.toString())
                profile.spiralAbyss?.let { ValueRow("深境螺旋", it) }
            }
            is StarRailProfile -> {
                ValueRow("アクティブ日数", profile.activeDays.toString())
                ValueRow("アチーブメント", profile.achievements.toString())
                ValueRow("キャラクター", profile.avatarCount.toString())
                profile.forgottenHall?.let { ValueRow("忘却の庭", it) }
            }
            is ZzzProfile -> {
                ValueRow("アチーブメント", profile.achievementCount.toString())
                ValueRow("エージェント", profile.agentCount.toString())
                ValueRow("ボンプ", profile.bangbooCount.toString())
            }
            is HonkaiProfile -> ValueRow("戦乙女", profile.battlesuitCount.toString())
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun CharacterList(
    characters: List<CharacterPreview>,
    features: UpstreamFeatureClient,
    details: Map<Int, JSONObject>,
    onDetail: (Int, JSONObject) -> Unit
) {
    val game = features.account.game
    var selected by remember(characters) { mutableStateOf<CharacterPreview?>(null) }
    var detailLoading by remember { mutableStateOf(false) }
    var detailError by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(selected?.id, characters) {
        detailError = null
        val character = selected ?: return@LaunchedEffect
        if (game !in setOf(ApiGame.GENSHIN, ApiGame.ZZZ) || character.id in details) return@LaunchedEffect
        detailLoading = true
        try {
            val result = features.detailedCharacters(listOf(character.id)).firstOrNull()
            if (result != null) onDetail(character.id, result)
        } catch (exception: CancellationException) {
            throw exception
        } catch (exception: Exception) {
            detailError = japaneseApiError(exception)
        } finally {
            detailLoading = false
        }
    }
    var visible by remember(characters) { mutableIntStateOf(24) }
    SectionCard("キャラクター ${characters.size} 人") {
        if (characters.isEmpty()) Text("キャラクター情報がありません")
        characters.take(visible).forEachIndexed { index, character ->
            if (index > 0) HorizontalDivider()
            Row(
                Modifier.fillMaxWidth().clickable { selected = character }.padding(vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                FeatureImage(character.icon)
                Column(Modifier.weight(1f)) {
                    Text(character.name.ifBlank { "キャラクター ${character.id}" }, fontWeight = FontWeight.SemiBold)
                    if (character.level > 0) Text("Lv.${character.level}", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (character.rarity > 0) Text(characterRarity(game, character.rarity))
            }
        }
        if (visible < characters.size) TextButton(onClick = { visible += 24 }) { Text("さらに表示") }
    }
    selected?.let { character ->
        AlertDialog(
            onDismissRequest = { selected = null },
            title = { Text(character.name.ifBlank { "キャラクター詳細" }) },
            text = {
                Column(Modifier.heightIn(max = 520.dp).verticalScroll(rememberScrollState())) {
                    if (detailLoading) LinearWavyProgressIndicator(Modifier.fillMaxWidth())
                    detailError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                    FeatureResult(details[character.id] ?: character.raw, "character")
                }
            },
            confirmButton = { TextButton(onClick = { selected = null }) { Text("閉じる") } }
        )
    }
}

@Composable
private fun DiaryControls(
    game: ApiGame,
    summary: DiarySummary?,
    month: String?,
    currency: Int,
    onMonth: (String?) -> Unit,
    onCurrency: (Int) -> Unit
) {
    val months = remember(game, summary) {
        if (game == ApiGame.ZZZ) {
            val options = summary?.raw?.optJSONArray("optional_month")
            return@remember if (options == null) emptyMap() else (0 until options.length())
                .map { options.optString(it) }.filter(String::isNotBlank)
                .associateWith(::localizedMonth)
        }
        val now = java.time.YearMonth.now(java.time.ZoneId.of("Asia/Tokyo"))
        (0L..2L).associate { offset ->
            val date = now.minusMonths(offset)
            val key = when (game) {
                ApiGame.STARRAIL -> date.format(java.time.format.DateTimeFormatter.ofPattern("yyyyMM"))
                else -> date.monthValue.toString()
            }
            key to "${date.year}年${date.monthValue}月"
        }
    }
    if (months.isNotEmpty()) {
        FeatureInput(FeatureField("month", "対象月", choices = months), month ?: summary?.month ?: months.keys.first()) { onMonth(it) }
    }
    val currencies = when (game) {
        ApiGame.GENSHIN -> mapOf("1" to "原石", "2" to "モラ")
        ApiGame.STARRAIL -> mapOf("1" to "星玉", "2" to "星軌チケット")
        else -> mapOf("1" to "ポリクローム", "2" to "マスターテープ", "3" to "ボンプチケット")
    }
    FeatureInput(FeatureField("type", "通貨", choices = currencies), currency.toString()) { onCurrency(it.toInt()) }
}

@Composable
private fun DiaryPanel(summary: DiarySummary, entries: List<JSONObject>?) {
    SectionCard(summary.month?.let(::localizedMonth) ?: "月次記録") {
        summary.currentPrimogems?.let { ValueRow("原石", it.toString()) }
        summary.currentMora?.let { ValueRow("モラ", it.toString()) }
        (summary.currentHcoin ?: summary.currentStellarJades)?.let { ValueRow("星玉", it.toString()) }
        summary.currentCredits?.let { ValueRow("信用ポイント", it.toString()) }
        summary.currentRailsPass?.let { ValueRow("星軌チケット", it.toString()) }
        summary.currentPolychromes?.let { ValueRow("ポリクローム", it.toString()) }
        summary.currentMasterTapes?.let { ValueRow("マスターテープ", it.toString()) }
        summary.currentBoopons?.let { ValueRow("ボンプチケット", it.toString()) }
        summary.categories.forEach { category ->
            Row(Modifier.fillMaxWidth()) {
                JapaneseContent(category.name.ifBlank { "その他" }, modifier = Modifier.weight(1f))
                Text(category.amount.toString())
            }
        }
        if (summary.currentPrimogems == null && summary.currentMora == null &&
            summary.currentHcoin == null && summary.currentStellarJades == null && summary.currentPolychromes == null &&
            summary.categories.isEmpty()
        ) {
            Text("集計を表示できませんでした")
        }
    }
    if (entries != null) SectionCard("獲得明細") {
        if (entries.isEmpty()) Text("明細はありません")
        else FeatureResult(JSONObject().put("list", JSONArray(entries)), "diary")
    }
}

@Composable
private fun TransactionPanel(transactions: List<TransactionItem>) {
    SectionCard("ゲーム内取引履歴") {
        if (transactions.isEmpty()) Text("取引はありません")
        transactions.forEach { item ->
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    JapaneseContent(item.action, modifier = Modifier.weight(1f))
                    Text(item.amount.toString())
                }
                Text(item.time, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (item != transactions.last()) HorizontalDivider()
        }
    }
}

@Composable
private fun ActionPanel(
    cookieProvider: () -> String,
    features: UpstreamFeatureClient,
    actions: UpstreamActions
) {
    val account = features.account
    val scope = rememberCoroutineScope()
    var busy by remember(account) { mutableStateOf(false) }
    var message by remember(account) { mutableStateOf<String?>(null) }
    var result by remember(account) { mutableStateOf<JSONObject?>(null) }
    var code by remember(account) { mutableStateOf("") }
    var rewardStatus by remember(account) { mutableStateOf<CheckInStatus?>(null) }
    var claimedItem by remember(account) { mutableStateOf<RewardItem?>(null) }
    var rewardsVersion by remember(account) { mutableIntStateOf(0) }
    LaunchedEffect(account, rewardsVersion) {
        rewardStatus = try {
            features.checkInStatus()
        } catch (exception: CancellationException) {
            throw exception
        } catch (_: Exception) {
            null
        }
    }
    val advancedActions = remember(account) {
        actions.availableActions(account).filterNot {
            it.name == "claim_daily_reward" || it.name == "redeem_code"
        }
    }
    var actionMenuExpanded by remember(account) { mutableStateOf(false) }
    var selectedAction by remember(account) { mutableStateOf<UpstreamActionDefinition?>(null) }
    var actionParameters by remember(account) { mutableStateOf<Map<String, String>>(emptyMap()) }
    var confirmAdvancedAction by remember(account) { mutableStateOf(false) }

    fun runAdvancedAction() {
        val definition = selectedAction ?: return
        val arguments = actionParameters.mapValues { (_, value) -> value.trim() }
        scope.launch {
            busy = true
            message = null
            result = null
            try {
                val response = actions.execute(cookieProvider(), account, definition.name, arguments)
                result = response
                message = "操作を完了しました"
            } catch (exception: CancellationException) {
                throw exception
            } catch (exception: Exception) {
                message = japaneseApiError(exception)
            } finally {
                busy = false
            }
        }
    }

    SectionCard("デイリーチェックイン") {
        rewardStatus?.let {
            ValueRow("本日", if (it.signedIn) "チェックイン済み" else "未チェックイン")
            ValueRow("今月のチェックイン", "${it.claimedDays} 日")
        }
        claimedItem?.let { reward ->
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                FeatureImage(reward.icon)
                Text("${reward.name} ×${reward.amount}")
            }
        }
        Button(
            onClick = {
                scope.launch {
                    busy = true
                    message = null
                    result = null
                    claimedItem = null
                    try {
                        claimedItem = actions.claimDailyRewardItem(cookieProvider(), account)
                        message = "チェックインしました"
                    } catch (exception: CancellationException) {
                        throw exception
                    } catch (exception: Exception) {
                        message = japaneseApiError(exception)
                    } finally {
                        rewardsVersion++
                        busy = false
                    }
                }
            },
            enabled = !busy && cookieProvider().isNotBlank() && rewardStatus?.signedIn != true,
            modifier = Modifier.fillMaxWidth()
        ) { Text(if (busy) "処理中…" else "デイリーチェックイン") }

    }
    if (account.region == ApiRegion.OVERSEAS &&
        account.game != ApiGame.HONKAI
    ) SectionCard("コード交換") {
            OutlinedTextField(
                value = code,
                onValueChange = { code = it.trim() },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("交換コード") },
                singleLine = true
            )
            Button(
                onClick = {
                    scope.launch {
                        busy = true
                        message = null
                        result = null
                        try {
                            val response = actions.redeemCode(cookieProvider(), account, code)
                            result = response
                            message = "コードを交換しました"
                        } catch (exception: CancellationException) {
                            throw exception
                        } catch (exception: Exception) {
                            message = japaneseApiError(exception)
                        } finally {
                            busy = false
                        }
                    }
                },
                enabled = !busy && code.isNotBlank() && cookieProvider().isNotBlank(),
                modifier = Modifier.fillMaxWidth()
            ) { Text("コードを交換") }
    }
    SectionCard("アカウント操作") {
        TextButton(onClick = { actionMenuExpanded = true }) {
            Text(selectedAction?.title ?: "操作を選択")
        }
        DropdownMenu(
            expanded = actionMenuExpanded,
            onDismissRequest = { actionMenuExpanded = false }
        ) {
            advancedActions.forEach { definition ->
                DropdownMenuItem(
                    text = { Text(definition.title) },
                    onClick = {
                        selectedAction = definition
                        actionParameters = emptyMap()
                        message = null
                        result = null
                        actionMenuExpanded = false
                    }
                )
            }
        }
        selectedAction?.let { definition ->
            val fields = actionFields(definition.required)
            fields.forEach { field ->
                key(field.key) {
                    val displayField = if (definition.name == "set_calculator_sync" && field.key == "public") {
                        field.copy(label = "所持データ連携", choices = mapOf("true" to "有効", "false" to "無効"))
                    } else field
                    FeatureInput(displayField, actionParameters[field.key].orEmpty()) {
                        actionParameters = actionParameters + (field.key to it)
                    }
                }
            }
            Button(
                onClick = {
                    if (definition.confirmationRequired) confirmAdvancedAction = true
                    else runAdvancedAction()
                },
                enabled = !busy && cookieProvider().isNotBlank() &&
                    fields.all { fieldReady(it, actionParameters[it.key].orEmpty().trim()) },
                modifier = Modifier.fillMaxWidth()
            ) { Text("実行") }
        }
    }
    message?.let { Text(it, color = MaterialTheme.colorScheme.onSurfaceVariant) }
    result?.takeIf { it.keys().asSequence().any { key -> key !in setOf("retcode", "message", "data") } }
        ?.let { SectionCard("操作結果") { FeatureResult(it) } }

    val pendingAction = selectedAction
    if (confirmAdvancedAction && pendingAction != null) {
        AlertDialog(
            onDismissRequest = { confirmAdvancedAction = false },
            title = { Text(pendingAction.title) },
            text = { Text("アカウントに変更を加える操作です。入力内容を確認して実行してください。") },
            confirmButton = {
                TextButton(onClick = {
                    confirmAdvancedAction = false
                    runAdvancedAction()
                }) { Text("実行") }
            },
            dismissButton = {
                TextButton(onClick = { confirmAdvancedAction = false }) { Text("キャンセル") }
            }
        )
    }
}

@Composable
private fun InfoCard(title: String, message: String) {
    SectionCard(title) { Text(message, color = MaterialTheme.colorScheme.onSurfaceVariant) }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun SectionCard(title: String, content: @Composable () -> Unit) {
    Card(
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
        ),
        shape = MaterialTheme.shapes.extraLarge
    ) {
        Column(
            Modifier.fillMaxWidth().padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(title, style = MaterialTheme.typography.titleMediumEmphasized)
            content()
        }
    }
}

@Composable
private fun ValueRow(label: String, value: String) {
    Row(verticalAlignment = Alignment.Top) {
        Text(label, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        Text(value, style = MaterialTheme.typography.bodyMedium)
    }
}

private fun characterRarity(game: ApiGame, rarity: Int): String =
    if (game == ApiGame.ZZZ) mapOf(5 to "S級", 4 to "A級", 3 to "B級")[rarity] ?: "★$rarity"
    else "★$rarity"
