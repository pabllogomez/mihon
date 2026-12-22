package mihon.feature.cloudflare

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.webkit.CookieManager
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import eu.kanade.presentation.components.AppBar
import eu.kanade.tachiyomi.ui.base.activity.BaseActivity
import eu.kanade.tachiyomi.util.system.setDefaultSettings
import eu.kanade.tachiyomi.util.system.setUserAgent
import eu.kanade.tachiyomi.util.system.toast
import eu.kanade.tachiyomi.util.view.setComposeContent
import kotlinx.coroutines.delay
import mihon.app.di.appGraph
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.rounded.Close
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.components.material.padding
import tachiyomi.presentation.core.i18n.stringResource
import kotlin.time.Duration.Companion.milliseconds

/**
 * Shows Cloudflare challenges for the person to solve, one after another, closing once they're through all of them.
 * A challenge is through when its site sets a new clearance cookie, which the app's requests then share.
 */
class CloudflareChallengeActivity : BaseActivity() {

    private var allSolved = false

    init {
        registerSecureActivity(this)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val urls = intent.getStringArrayListExtra(URLS_KEY).orEmpty()
        val userAgents = intent.getStringArrayListExtra(USER_AGENTS_KEY).orEmpty()
        val challenges = urls.zip(userAgents, ::CloudflareChallenge)
        if (challenges.isEmpty()) {
            finish()
            return
        }

        setComposeContent {
            var index by rememberSaveable { mutableIntStateOf(0) }
            val challenge = challenges[index]

            LaunchedEffect(index) {
                // A clearance the site no longer takes may still be around, so only a new one counts
                val staleClearance = clearance(challenge.url)
                while (clearance(challenge.url).let { it == null || it == staleClearance }) delay(CHECK_INTERVAL)
                if (index < challenges.lastIndex) {
                    index++
                } else {
                    allSolved = true
                    if (challenges.size > 1) toast(MR.strings.cloudflare_challenges_done)
                    finish()
                }
            }

            Scaffold(
                topBar = {
                    AppBar(
                        title = stringResource(MR.strings.cloudflare_challenge_title),
                        subtitle = if (challenges.size > 1) {
                            "${challenge.host} · ${index + 1}/${challenges.size}"
                        } else {
                            challenge.host
                        },
                        navigateUp = ::finish,
                        navigationIcon = MaterialSymbols.Rounded.Close,
                    )
                },
            ) { contentPadding ->
                Column(modifier = Modifier.padding(contentPadding)) {
                    Text(
                        text = stringResource(MR.strings.cloudflare_challenge_hint),
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(MaterialTheme.padding.medium),
                    )
                    key(index) {
                        AndroidView(
                            factory = { context ->
                                WebView(context).apply {
                                    setDefaultSettings()
                                    // The clearance only works with the user agent the app's requests send
                                    setUserAgent(challenge.userAgent)
                                    webViewClient = WebViewClient()
                                    loadUrl(challenge.url)
                                }
                            },
                            onRelease = { webView -> webView.destroy() },
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }
            }
        }
    }

    override fun onDestroy() {
        if (isFinishing) appGraph.cloudflareChallenges.onClosed(allSolved)
        super.onDestroy()
    }

    private fun clearance(url: String): String? {
        val cookies = CookieManager.getInstance().getCookie(url) ?: return null
        return cookies.split(';')
            .map { it.trim() }
            .firstOrNull { it.startsWith("cf_clearance=") }
            ?.substringAfter('=')
    }

    companion object {
        private const val URLS_KEY = "urls"
        private const val USER_AGENTS_KEY = "user_agents"

        fun newIntent(context: Context, challenges: List<CloudflareChallenge>): Intent {
            return Intent(context, CloudflareChallengeActivity::class.java).apply {
                putStringArrayListExtra(URLS_KEY, ArrayList(challenges.map { it.url }))
                putStringArrayListExtra(USER_AGENTS_KEY, ArrayList(challenges.map { it.userAgent }))
            }
        }
    }
}

private val CHECK_INTERVAL = 500.milliseconds
