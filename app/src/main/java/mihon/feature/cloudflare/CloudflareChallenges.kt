package mihon.feature.cloudflare

import android.content.Context
import android.content.Intent
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ProcessLifecycleOwner
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import eu.kanade.tachiyomi.network.interceptor.CloudflareChallengeSolver
import okhttp3.HttpUrl.Companion.toHttpUrl
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.locks.ReentrantLock
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

/**
 * Shows the person Cloudflare challenges that need them, one at a time, while they're using the app. During
 * background work, such as a library update, it keeps them instead, to be solved together at the end.
 */
@Inject
@SingleIn(AppScope::class)
@ContributesBinding(AppScope::class)
class CloudflareChallenges(private val context: Context) : CloudflareChallengeSolver {

    private val showing = ReentrantLock()
    private val backgroundWork = AtomicInteger(0)
    private val kept = ConcurrentHashMap<String, CloudflareChallenge>()

    @Volatile private var closed: CountDownLatch? = null

    @Volatile private var solved = false

    @Volatile private var declineUntil = 0L

    override fun solve(url: String, userAgent: String): Boolean {
        if (backgroundWork.get() > 0) {
            val challenge = CloudflareChallenge(url, userAgent)
            kept.putIfAbsent(challenge.host, challenge)
            return false
        }
        val inForeground = ProcessLifecycleOwner.get().lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
        // Many sources searched at once would otherwise ask one after another, and the person just said no
        val recentlyDeclined = System.currentTimeMillis() < declineUntil
        if (!inForeground || recentlyDeclined || !showing.tryLock()) return false
        try {
            val latch = CountDownLatch(1)
            closed = latch
            solved = false
            val intent = CloudflareChallengeActivity.newIntent(context, listOf(CloudflareChallenge(url, userAgent)))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
            latch.await(PERSON_TIMEOUT.inWholeSeconds, TimeUnit.SECONDS)
            if (!solved) declineUntil = System.currentTimeMillis() + DECLINE_PAUSE.inWholeMilliseconds
            return solved
        } finally {
            closed = null
            showing.unlock()
        }
    }

    /** Called when the challenge screen closes, telling a waiting request whether the person got through. */
    fun onClosed(allSolved: Boolean) {
        solved = allSolved
        closed?.countDown()
    }

    /** Keeps challenges instead of showing them until [finishBackgroundWork]. */
    fun startBackgroundWork() {
        if (backgroundWork.getAndIncrement() == 0) kept.clear()
    }

    /** The challenges kept since [startBackgroundWork], one for each site. */
    fun keptChallenges(): List<CloudflareChallenge> = kept.values.toList()

    fun finishBackgroundWork() {
        backgroundWork.decrementAndGet()
    }
}

data class CloudflareChallenge(val url: String, val userAgent: String) {
    val host: String get() = url.toHttpUrl().host
}

// Below the time a request may take, two minutes, so it can still go through once the person is done
private val PERSON_TIMEOUT = 90.seconds
private val DECLINE_PAUSE = 1.minutes
