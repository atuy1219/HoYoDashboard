package com.atuy.hoyodashboard

import android.app.Activity
import android.os.Bundle
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalToggleButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role as SemanticsRole
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.atuy.hoyodashboard.ui.theme.HoYoTheme

class LoginActivity : ComponentActivity() {
    private var browser: WebView? = null
    private var loadProgress by mutableIntStateOf(0)
    private var cookieDetected by mutableStateOf(false)
    private var selectedSite by mutableIntStateOf(0)

    @OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val manager = CookieManager.getInstance()
        manager.setAcceptCookie(true)
        cookieDetected = extractValidCookies() != null

        setContent {
            HoYoTheme {
                Scaffold(
                    topBar = {
                        TopAppBar(
                            navigationIcon = {
                                IconButton(onClick = { finish() }) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                        contentDescription = "戻る"
                                    )
                                }
                            },
                            title = { Text("アカウント連携") },
                            actions = {
                                Button(
                                    onClick = { finishLogin() },
                                    modifier = Modifier.padding(end = 8.dp)
                                ) {
                                    if (cookieDetected) {
                                        Icon(Icons.Rounded.CheckCircle, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                    }
                                    Text("連携する")
                                }
                            }
                        )
                    }
                ) { innerPadding ->
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween)
                        ) {
                            FilledTonalToggleButton(
                                checked = selectedSite == 0,
                                onCheckedChange = {
                                    selectedSite = 0
                                    browser?.loadUrl("https://www.hoyolab.com/")
                                },
                                shapes = ButtonGroupDefaults.connectedLeadingButtonShapes(),
                                modifier = Modifier
                                    .weight(1f)
                                    .semantics { this.role = SemanticsRole.RadioButton }
                            ) { Text("HoYoLAB（グローバル）") }

                            FilledTonalToggleButton(
                                checked = selectedSite == 1,
                                onCheckedChange = {
                                    selectedSite = 1
                                    browser?.loadUrl("https://www.miyoushe.com/")
                                },
                                shapes = ButtonGroupDefaults.connectedTrailingButtonShapes(),
                                modifier = Modifier
                                    .weight(1f)
                                    .semantics { this.role = SemanticsRole.RadioButton }
                            ) { Text("米游社（中国）") }
                        }

                        if (loadProgress in 1..99) {
                            LinearProgressIndicator(
                                progress = { loadProgress / 100f },
                                modifier = Modifier.fillMaxWidth()
                            )
                        }

                        Surface(
                            color = if (cookieDetected) {
                                MaterialTheme.colorScheme.primaryContainer
                            } else {
                                MaterialTheme.colorScheme.surfaceContainerLow
                            },
                            contentColor = if (cookieDetected) {
                                MaterialTheme.colorScheme.onPrimaryContainer
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                if (cookieDetected) {
                                    Icon(
                                        Icons.Rounded.CheckCircle,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                                Text(
                                    text = if (cookieDetected) {
                                        "ログインを検出しました。右上の「連携する」を押して完了できます。"
                                    } else {
                                        "ログイン後、右上の「連携する」を押してください。"
                                    },
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                        }

                        AndroidView(
                            factory = { context ->
                                WebView(context).also { view ->
                                    browser = view
                                    view.settings.javaScriptEnabled = true
                                    view.settings.domStorageEnabled = true
                                    view.settings.allowFileAccess = false
                                    view.settings.allowContentAccess = false
                                    view.settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                                    view.webChromeClient = object : WebChromeClient() {
                                        override fun onProgressChanged(view: WebView?, newProgress: Int) {
                                            loadProgress = newProgress
                                            if (newProgress >= 80) {
                                                cookieDetected = extractValidCookies() != null
                                            }
                                        }
                                    }
                                    view.webViewClient = object : WebViewClient() {
                                        override fun onPageFinished(view: WebView?, url: String?) {
                                            super.onPageFinished(view, url)
                                            cookieDetected = extractValidCookies() != null
                                        }
                                    }
                                    manager.setAcceptThirdPartyCookies(view, true)
                                    view.loadUrl("https://www.hoyolab.com/")
                                }
                            },
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                        )
                    }
                }
            }
        }
    }

    private fun extractValidCookies(): String? {
        val manager = CookieManager.getInstance()
        val allowed = setOf(
            "ltuid", "ltoken", "ltuid_v2", "ltoken_v2", "ltmid", "ltmid_v2",
            "account_id", "account_id_v2", "account_mid_v2", "stuid",
            "cookie_token", "cookie_token_v2", "stoken", "stoken_v2",
            "login_ticket", "login_ticket_token", "e_nap_token", "e_hkrpg_token", "e_lrsag"
        )
        val cookies = linkedMapOf<String, String>()
        listOf(
            "https://www.hoyolab.com", "https://hoyolab.com",
            "https://act.hoyolab.com", "https://account.hoyoverse.com",
            "https://api-account-os.hoyoverse.com", "https://api-os-takumi.mihoyo.com",
            "https://bbs-api-os.hoyolab.com", "https://api-takumi.mihoyo.com",
            "https://api-takumi-record.mihoyo.com", "https://sg-public-api.hoyolab.com",
            "https://sg-act-public-api.hoyolab.com", "https://passport-api.mihoyo.com",
            "https://www.miyoushe.com", "https://bbs.mihoyo.com", "https://account.mihoyo.com"
        ).forEach { site ->
            manager.getCookie(site)?.split(';')?.forEach { part ->
                val separator = part.indexOf('=')
                if (separator > 0) {
                    val name = part.substring(0, separator).trim()
                    val value = part.substring(separator + 1).trim()
                    if (name in allowed && value.isNotBlank()) cookies[name] = value
                }
            }
        }
        val valid = (cookies.containsKey("ltuid_v2") && cookies.containsKey("ltoken_v2")) ||
            (cookies.containsKey("ltuid") && cookies.containsKey("ltoken")) ||
            (cookies.containsKey("stoken_v2") && cookies.containsKey("ltmid_v2"))
        if (!valid) return null
        return cookies.entries.joinToString("; ") { "${it.key}=${it.value}" }
    }

    private fun finishLogin() {
        CookieManager.getInstance().flush()
        val cookieHeader = extractValidCookies()
        if (cookieHeader == null) {
            Toast.makeText(this, "HoYoLABまたは米游社にログインしてください", Toast.LENGTH_LONG).show()
            return
        }
        SecureCookieStore.save(this, cookieHeader)
        setResult(Activity.RESULT_OK)
        finish()
    }

    override fun onDestroy() {
        browser?.stopLoading()
        browser?.destroy()
        browser = null
        super.onDestroy()
    }
}
