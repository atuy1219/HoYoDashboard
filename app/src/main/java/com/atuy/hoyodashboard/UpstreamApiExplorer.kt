package com.atuy.hoyodashboard

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.atuy.hoyodashboard.api.ApiAccount
import com.atuy.hoyodashboard.api.ApiGame
import com.atuy.hoyodashboard.api.ApiMethod
import com.atuy.hoyodashboard.api.Role
import com.atuy.hoyodashboard.api.UpstreamCatalog
import com.atuy.hoyodashboard.data.DashboardRepository
import com.atuy.hoyodashboard.ui.StatusPill
import com.atuy.hoyodashboard.ui.theme.HoYoColors
import com.atuy.hoyodashboard.ui.theme.visualTheme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

private sealed interface LoadState {
    data object Fetching : LoadState
    data class Ready(val json: String) : LoadState
    data class Failed(val message: String) : LoadState
}

@Composable
internal fun UpstreamApiExplorer(role: Role) {
    val context = LocalContext.current
    val client = DashboardRepository.upstreamClient
    val account = remember(role) { ApiAccount.from(role) }
    val methods = remember(role.game) { client.available(ApiGame.from(role.game)) }
    val theme = role.game.visualTheme()

    val coroutineScope = rememberCoroutineScope()
    val permits = remember { Semaphore(3) }
    var query by remember { mutableStateOf("") }
    var states by remember(role.uid) { mutableStateOf<Map<String, LoadState>>(emptyMap()) }
    var openedCategory by remember { mutableStateOf<String?>(null) }
    var selectedResult by remember { mutableStateOf<String?>(null) }
    var parameterMethod by remember { mutableStateOf<ApiMethod?>(null) }
    var parameterText by remember { mutableStateOf("") }

    val filteredMethods = remember(methods, query) {
        val q = query.trim().lowercase()
        if (q.isEmpty()) methods
        else methods.filter {
            it.title.lowercase().contains(q) ||
                it.name.lowercase().contains(q) ||
                it.category.lowercase().contains(q)
        }
    }
    val categories = remember(filteredMethods) { filteredMethods.groupBy { it.category } }

    suspend fun fetch(method: ApiMethod, arguments: Map<String, String> = emptyMap(), force: Boolean = false) {
        val cookie = withContext(Dispatchers.IO) { SecureCookieStore.read(context) }
        if (cookie.isNullOrBlank()) {
            states = states + (method.name to LoadState.Failed("HoYoLABにログインしてください"))
            return
        }
        states = states + (method.name to LoadState.Fetching)
        try {
            permits.withPermit {
                val result = client.call(cookie, account, method, arguments, forceRefresh = force)
                states = states + (method.name to LoadState.Ready(result.toString(2)))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            states = states + (method.name to LoadState.Failed(e.message ?: "取得失敗"))
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    "API エクスプローラー",
                    style = MaterialTheme.typography.titleLarge,
                    color = HoYoColors.TextPrimary
                )
                Text(
                    "必要な項目のみオンデマンド取得（メモリキャッシュ対応）",
                    style = MaterialTheme.typography.bodySmall,
                    color = HoYoColors.TextSecondary
                )
            }
            val successes = states.values.count { it is LoadState.Ready }
            StatusPill(
                text = "$successes / ${methods.size}",
                textColor = theme.accent,
                backgroundColor = theme.badgeBg
            )
        }

        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            placeholder = { Text("API名・カテゴリで検索...") },
            leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth()
        )

        categories.forEach { (category, entries) ->
            val expanded = openedCategory == category || query.isNotBlank()
            val readyCount = entries.count { states[it.name] is LoadState.Ready }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(HoYoColors.Surface)
                    .border(1.dp, HoYoColors.Border, RoundedCornerShape(18.dp))
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { openedCategory = if (openedCategory == category) null else category }
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        category,
                        style = MaterialTheme.typography.titleMedium,
                        color = HoYoColors.TextPrimary,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        "$readyCount / ${entries.size}",
                        style = MaterialTheme.typography.labelSmall,
                        color = HoYoColors.TextSecondary
                    )
                    Spacer(Modifier.width(6.dp))
                    Icon(
                        imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                        contentDescription = null,
                        tint = HoYoColors.TextSecondary
                    )
                }

                if (expanded) {
                    val autoEntries = entries.filter { it.readOnly && it.required.isEmpty() && !it.authKeyRequired }
                    if (autoEntries.size > 1) {
                        HorizontalDivider(color = HoYoColors.Border)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 4.dp),
                            horizontalArrangement = Arrangement.End
                        ) {
                            TextButton(onClick = {
                                autoEntries.forEach { m ->
                                    coroutineScope.launch { fetch(m) }
                                }
                            }) {
                                Text("このカテゴリを一括取得", color = theme.accent)
                            }
                        }
                    }

                    entries.forEach { method ->
                        val status = states[method.name]
                        HorizontalDivider(color = HoYoColors.Border)
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    when {
                                        status is LoadState.Ready -> selectedResult = method.name
                                        method.authKeyRequired || method.required.isNotEmpty() -> {
                                            parameterMethod = method
                                            parameterText = ""
                                        }
                                        else -> coroutineScope.launch { fetch(method) }
                                    }
                                }
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        method.title,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.Medium,
                                        color = HoYoColors.TextPrimary
                                    )
                                    Text(
                                        method.name,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = HoYoColors.TextMuted
                                    )
                                }
                                when (status) {
                                    null -> StatusPill(
                                        text = if (method.required.isNotEmpty() || method.authKeyRequired) "引数必要" else "取得",
                                        textColor = HoYoColors.TextSecondary,
                                        backgroundColor = HoYoColors.SurfaceElevated
                                    )
                                    LoadState.Fetching -> CircularProgressIndicator(
                                        modifier = Modifier.size(18.dp),
                                        strokeWidth = 2.dp,
                                        color = theme.accent
                                    )
                                    is LoadState.Ready -> StatusPill(
                                        text = "表示",
                                        textColor = HoYoColors.Success,
                                        backgroundColor = HoYoColors.SuccessBg
                                    )
                                    is LoadState.Failed -> StatusPill(
                                        text = "失敗",
                                        textColor = HoYoColors.Danger,
                                        backgroundColor = HoYoColors.DangerBg
                                    )
                                }
                            }
                            if (status is LoadState.Failed) {
                                Text(
                                    status.message,
                                    color = HoYoColors.Danger,
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    val currentMethod = parameterMethod
    if (currentMethod != null) {
        val keys = currentMethod.required + if (currentMethod.authKeyRequired) setOf("authkey") else emptySet()
        AlertDialog(
            onDismissRequest = { parameterMethod = null },
            containerColor = HoYoColors.Surface,
            title = { Text(currentMethod.title) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "必要なパラメータ: ${keys.joinToString(", ")}",
                        style = MaterialTheme.typography.bodySmall,
                        color = HoYoColors.TextSecondary
                    )
                    OutlinedTextField(
                        value = parameterText,
                        onValueChange = { parameterText = it },
                        label = { Text("key=value（1行につき1件）") },
                        minLines = 3,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    val params = parameterText.lines().mapNotNull {
                        val index = it.indexOf('=')
                        if (index <= 0) null else it.substring(0, index).trim() to it.substring(index + 1).trim()
                    }.toMap()
                    parameterMethod = null
                    coroutineScope.launch { fetch(currentMethod, params, force = true) }
                }) { Text("取得") }
            },
            dismissButton = { TextButton(onClick = { parameterMethod = null }) { Text("キャンセル") } }
        )
    }

    val resultKey = selectedResult
    if (resultKey != null) {
        val result = states[resultKey]
        val contentText = when (result) {
            is LoadState.Ready -> result.json
            is LoadState.Failed -> result.message
            else -> "利用できるレスポンスがありません"
        }
        AlertDialog(
            onDismissRequest = { selectedResult = null },
            containerColor = HoYoColors.Surface,
            title = { Text(UpstreamCatalog.find(resultKey)?.title ?: resultKey) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Text(
                        text = contentText,
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = FontFamily.Monospace,
                        color = HoYoColors.TextPrimary
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = {
                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                    cm?.setPrimaryClip(ClipData.newPlainText(resultKey, contentText))
                    Toast.makeText(context, "JSONをコピーしました", Toast.LENGTH_SHORT).show()
                }) {
                    Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("コピー")
                }
            },
            confirmButton = { TextButton(onClick = { selectedResult = null }) { Text("閉じる") } }
        )
    }
}
