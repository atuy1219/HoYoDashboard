package com.atuy.hoyodashboard.widget

import android.app.Activity
import android.appwidget.AppWidgetManager
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.atuy.hoyodashboard.api.Game
import com.atuy.hoyodashboard.data.DashboardCache
import com.atuy.hoyodashboard.ui.GameBadgeIcon
import com.atuy.hoyodashboard.ui.theme.HoYoColors
import com.atuy.hoyodashboard.ui.theme.HoYoTheme
import com.atuy.hoyodashboard.ui.theme.visualTheme

class WidgetConfigActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        )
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

        setContent {
            HoYoTheme {
                var selected by remember { mutableStateOf(initialSelection) }

                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(HoYoColors.Background)
                        .safeDrawingPadding()
                        .padding(20.dp),
                    verticalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        Text(
                            "ウィジェットに表示するゲーム",
                            style = MaterialTheme.typography.headlineSmall,
                            color = HoYoColors.TextPrimary
                        )
                        Text(
                            "ホーム画面でリアルタイムの残量・満タン時刻・デイリー進捗を表示するタイトルを選んでください。",
                            style = MaterialTheme.typography.bodyMedium,
                            color = HoYoColors.TextSecondary
                        )

                        Spacer(Modifier.height(4.dp))

                        Game.entries.filter { it != Game.TOT }.forEach { game ->
                            val isSelected = selected == game
                            val theme = game.visualTheme()
                            val role = cachedByGame[game]?.role
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(18.dp))
                                    .background(
                                        if (isSelected) theme.cardTint else HoYoColors.Surface
                                    )
                                    .border(
                                        width = if (isSelected) 1.5.dp else 1.dp,
                                        color = if (isSelected) theme.accent else HoYoColors.Border,
                                        shape = RoundedCornerShape(18.dp)
                                    )
                                    .clickable { selected = game }
                                    .padding(16.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                GameBadgeIcon(game = game, size = 44.dp)
                                Spacer(Modifier.width(14.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        game.label,
                                        style = MaterialTheme.typography.titleMedium,
                                        color = HoYoColors.TextPrimary
                                    )
                                    Text(
                                        role?.let { "${it.nickname} · ${it.uid}" } ?: "${game.resource}を表示",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = HoYoColors.TextSecondary
                                    )
                                }
                                if (isSelected) {
                                    Icon(
                                        imageVector = Icons.Rounded.CheckCircle,
                                        contentDescription = "選択中",
                                        tint = theme.accent
                                    )
                                }
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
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
                            modifier = Modifier
                                .weight(2f)
                                .height(50.dp),
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = HoYoColors.BrandPrimary,
                                contentColor = Color(0xFF0A1229)
                            )
                        ) {
                            Text("ウィジェットを配置", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }
}
