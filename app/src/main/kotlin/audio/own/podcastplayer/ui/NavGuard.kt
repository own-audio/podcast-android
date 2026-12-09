package audio.own.podcastplayer.ui

import androidx.lifecycle.Lifecycle
import androidx.navigation.NavHostController

/**
 * Whether the page on top has finished arriving. A second tap during a page's transition found
 * the previous page still on screen: two quick taps on a tile opened its page twice, and Back then
 * led to the same page again.
 */
private val NavHostController.isSettled: Boolean
    get() = currentBackStackEntry?.lifecycle?.currentState?.isAtLeast(Lifecycle.State.RESUMED) == true

/** Opens [route] from a tap; ignored while a page is still coming or going. */
fun NavHostController.open(route: String) {
    if (isSettled) navigate(route)
}

/** Back from a tap, once per page: two quick taps on Back leave only one page. */
fun NavHostController.back() {
    if (isSettled && previousBackStackEntry != null) popBackStack()
}
