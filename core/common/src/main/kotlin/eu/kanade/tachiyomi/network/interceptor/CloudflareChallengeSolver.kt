package eu.kanade.tachiyomi.network.interceptor

/** Asks the person to solve a Cloudflare challenge that needs them, such as ticking a box. */
fun interface CloudflareChallengeSolver {

    /**
     * Shows the challenge at [url] with [userAgent], which its clearance will be tied to, and waits until the person
     * solves it or gives up. Returns whether they solved it, or false at once when they can't be asked now.
     */
    fun solve(url: String, userAgent: String): Boolean
}
