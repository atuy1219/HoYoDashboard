package com.atuy.hoyodashboard

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.atuy.hoyodashboard.api.ApiRegion
import com.atuy.hoyodashboard.api.Game
import com.atuy.hoyodashboard.data.DashboardRepository
import com.atuy.hoyodashboard.ui.DashboardScreen
import com.atuy.hoyodashboard.ui.theme.HoYoTheme
import com.atuy.hoyodashboard.widget.WidgetUpdater
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private var pendingDeepLink by mutableStateOf<Pair<Game, String?>?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        DashboardRepository.hydrate(this)
        parseDeepLink(intent)

        setContent {
            HoYoDashboardApp(
                deepLink = pendingDeepLink,
                onDeepLinkConsumed = { pendingDeepLink = null }
            )
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        parseDeepLink(intent)
    }

    private fun parseDeepLink(intent: Intent?) {
        val gameName = intent?.getStringExtra(WidgetUpdater.EXTRA_GAME) ?: return
        val game = runCatching { Game.valueOf(gameName) }.getOrNull() ?: return
        val uid = intent.getStringExtra(WidgetUpdater.EXTRA_UID)
        pendingDeepLink = game to uid
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun HoYoDashboardApp(
    deepLink: Pair<Game, String?>?,
    onDeepLinkConsumed: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val state by DashboardRepository.state.collectAsStateWithLifecycle()
    var selectedKey by remember { mutableStateOf<Triple<Game, String, ApiRegion>?>(null) }
    val canPinWidget = remember { WidgetUpdater.canPinWidget(context) }

    val loginLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            scope.launch {
                DashboardRepository.refresh(context, force = true)
            }
        }
    }

    LaunchedEffect(state.linked) {
        if (state.linked) {
            DashboardRepository.refresh(context, force = true)
        }
    }

    LaunchedEffect(state.linked) {
        while (state.linked) {
            delay(5 * 60 * 1000L)
            DashboardRepository.refresh(context, force = true)
        }
    }

    LaunchedEffect(deepLink, state.items) {
        if (deepLink != null && state.items.isNotEmpty()) {
            val (game, uid) = deepLink
            val match = state.items.firstOrNull {
                it.role.game == game && (uid.isNullOrBlank() || it.role.uid == uid)
            } ?: state.items.firstOrNull { it.role.game == game }
            if (match != null) {
                selectedKey = Triple(match.role.game, match.role.uid, match.role.region)
                onDeepLinkConsumed()
            }
        }
    }

    val selectedItem = remember(selectedKey, state.items) {
        val key = selectedKey ?: return@remember null
        state.items.firstOrNull {
            it.role.game == key.first && it.role.uid == key.second && it.role.region == key.third
        }
    }

    HoYoTheme {
        val spatialSpec = MaterialTheme.motionScheme.defaultSpatialSpec<androidx.compose.ui.unit.IntOffset>()
        val effectsSpec = MaterialTheme.motionScheme.defaultEffectsSpec<Float>()

        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.surface
        ) {
            AnimatedContent(
                targetState = selectedItem,
                transitionSpec = {
                    if (targetState != null && initialState == null) {
                        (slideInHorizontally(spatialSpec) { it / 4 } + fadeIn(effectsSpec)) togetherWith
                            (slideOutHorizontally(spatialSpec) { -it / 5 } + fadeOut(effectsSpec))
                    } else if (targetState == null && initialState != null) {
                        (slideInHorizontally(spatialSpec) { -it / 4 } + fadeIn(effectsSpec)) togetherWith
                            (slideOutHorizontally(spatialSpec) { it / 5 } + fadeOut(effectsSpec))
                    } else {
                        fadeIn(effectsSpec) togetherWith fadeOut(effectsSpec)
                    }
                },
                label = "screenTransition"
            ) { activeItem ->
                if (activeItem != null) {
                    GameDetailScreen(
                        item = activeItem,
                        isRefreshing = state.isRefreshing,
                        onBack = { selectedKey = null },
                        onRefresh = {
                            scope.launch { DashboardRepository.refresh(context, force = true) }
                        }
                    )
                } else {
                    DashboardScreen(
                        state = state,
                        onLoginClick = {
                            loginLauncher.launch(Intent(context, LoginActivity::class.java))
                        },
                        onRefresh = {
                            scope.launch { DashboardRepository.refresh(context, force = true) }
                        },
                        onSelectItem = { item ->
                            selectedKey = Triple(item.role.game, item.role.uid, item.role.region)
                        },
                        onClaimDailyRewards = {
                            scope.launch {
                                DashboardRepository.claimDailyCheckIn(
                                    context,
                                    state.items.map { it.role }
                                )
                            }
                        },
                        onDismissCheckInMessage = {
                            DashboardRepository.clearCheckInMessage()
                        },
                        onUnlink = {
                            selectedKey = null
                            scope.launch { DashboardRepository.unlink(context) }
                        },
                        onPinAllGamesWidget = {
                            if (!WidgetUpdater.requestPinAllGamesWidget(context)) {
                                Toast.makeText(
                                    context,
                                    "ホーム画面を長押し > ウィジェット から追加してください",
                                    Toast.LENGTH_LONG
                                ).show()
                            }
                        },
                        onPinSingleGameWidget = {
                            if (!WidgetUpdater.requestPinSingleGameWidget(context)) {
                                Toast.makeText(
                                    context,
                                    "ホーム画面を長押し > ウィジェット から追加してください",
                                    Toast.LENGTH_LONG
                                ).show()
                            }
                        },
                        canPinWidget = canPinWidget
                    )
                }
            }
        }
    }
}
