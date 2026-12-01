package io.github.aedev.flow.ui.screens.home

import io.github.aedev.flow.data.model.Video

/** How many of YouTube's own picks lead each run before one of GFlow's. */
internal const val ACCOUNT_HOME_RUN = 2

/** How long Home waits for the account's YouTube recommendations before painting without them. */
internal const val ACCOUNT_HOME_TIMEOUT_MS = 6_000L

/**
 * The signed-in account's YouTube recommendations woven into GFlow's own mix: [run] of YouTube's
 * picks, in YouTube's order, then one of GFlow's, so Home reads like the YouTube home page while
 * still surfacing what the on-device engine found. Each video appears once, at its first place;
 * whichever list is longer fills the tail.
 */
internal fun blendAccountRecommendations(
    account: List<Video>,
    flow: List<Video>,
    run: Int = ACCOUNT_HOME_RUN,
): List<Video> {
    if (account.isEmpty()) return flow
    if (flow.isEmpty()) return account.distinctBy { it.id }
    val seen = HashSet<String>()
    val result = ArrayList<Video>(account.size + flow.size)
    val fromAccount = account.iterator()
    val fromFlow = flow.iterator()

    fun takeNext(source: Iterator<Video>): Boolean {
        while (source.hasNext()) {
            val video = source.next()
            if (seen.add(video.id)) {
                result += video
                return true
            }
        }
        return false
    }

    while (fromAccount.hasNext() || fromFlow.hasNext()) {
        repeat(run.coerceAtLeast(1)) { takeNext(fromAccount) }
        takeNext(fromFlow)
    }
    return result
}
