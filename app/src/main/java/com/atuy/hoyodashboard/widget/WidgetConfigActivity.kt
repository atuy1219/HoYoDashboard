package com.atuy.hoyodashboard.widget

import android.app.Activity
import android.appwidget.AppWidgetManager
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.atuy.hoyodashboard.api.Game
import com.atuy.hoyodashboard.data.DashboardCache
import com.atuy.hoyodashboard.ui.GameAvatarBadge
import com.atuy.hoyodashboard.ui.theme.HoYoTheme

class WidgetConfigActivity : ComponentActivity() {
    @OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)

        val appWidgetId = intent?.extras?.getInt(
            AppWidgetManager.EXTRA_APPWIDGET_ID,
            AppWidgetManager.INVALID_APPWIDGET_ID
        ) ?: AppWidgetManager.INVALID_APPWIDGET_ID

        setResult(Activity.RESULT_CANCELED)
        if (appWidgetId == AppWidgetManager.INVALID_APPWIDGET_ID) {
            finish()
            return
        }

        val cachedByGame = DashboardCache.read(this)?.items?.associateBy { it.role.game }.orEmpty()
        val initialSelection = WidgetUpdater.getGameForWidget(this, appWidgetId)
        val selectableGames = Game.entries.filter { it != Game.TOT }

        setContent {
            HoYoTheme {
                var selected by remember { mutableStateOf(initialSelection) }

                Scaffold(
                    modifier = Modifier.fillMaxSize(),
                    containerColor = MaterialTheme.colorScheme.surface,
                    topBar = {
                        TopAppBar(
                            colors = TopAppBarDefaults.topAppBarColors(
                                containerColor = MaterialTheme.colorScheme.surface
                            ),
                            title = {
                                Text(
                                    text = "ウィジェット設定",
                                    style = MaterialTheme.typography.titleLargeEmphasized
                                )
                            }
                        )
                    },
                    bottomBar = {
                        Surface(
                            color = MaterialTheme.colorScheme.surface,
                            tonalElevation = 2.dp
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .navigationBarsPadding()
                                    .padding(horizontal = 16.dp, vertical = 12.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                TextButton(
                                    onClick = { finish() },
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text("キャンセル")
                                }
                                Button(
                                    onClick = {
                                        WidgetUpdater.saveGameForWidget(this@WidgetConfigActivity, appWidgetId, selected)
                                        val manager = AppWidgetManager.getInstance(this@WidgetConfigActivity)
                                        WidgetUpdater.updateSingleGameWidgets(
                                            this@WidgetConfigActivity,
                                            manager,
                                            intArrayOf(appWidgetId)
                                        )
                                        WidgetSyncWorker.schedulePeriodic(this@WidgetConfigActivity)
                                        WidgetSyncWorker.enqueueImmediate(this@WidgetConfigActivity)
                                        setResult(
                                            Activity.RESULT_OK,
                                            Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
                                        )
                                        finish()
                                    },
                                    modifier = Modifier.weight(2f)
                                ) {
                                    Text("ウィジェットを配置")
                                }
                            }
                        }
                    }
                ) { innerPadding ->
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding)
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = "表示するゲームを選択",
                                style = MaterialTheme.typography.headlineSmallEmphasized
                            )
                            Text(
                                text = "ホーム画面でリアルタイムの残量・満タン時刻・デイリー進捗を表示するタイトルを選んでください。",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            selectableGames.forEachIndexed { index, game ->
                                val isSelected = selected == game
                                val role = cachedByGame[game]?.role

                                SegmentedListItem(
                                    selected = isSelected,
                                    onClick = { selected = game },
                                    shapes = ListItemDefaults.segmentedShapes(
                                        index = index,
                                        count = selectableGames.size
                                    ),
                                    colors = ListItemDefaults.segmentedColors(),
                                    leadingContent = {
                                        GameAvatarBadge(game = game, size = 44.dp)
                                    },
                                    supportingContent = {
                                        Text(
                                            text = role?.let { "${it.nickname} · ${it.uid}" } ?: "${game.resource}を表示"
                                        )
                                    },
                                    trailingContent = {
                                        RadioButton(
                                            selected = isSelected,
                                            onClick = null
                                        )
                                    }
                                ) {
                                    Text(
                                        text = game.label,
                                        style = MaterialTheme.typography.titleMediumEmphasized
                                    )
                                }
                            }
                        }

                        Spacer(Modifier.height(8.dp))
                    }
                }
            }
        }
    }
}
