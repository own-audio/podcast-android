package audio.own.podcastplayer.ui

import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Taps that land while a page is still arriving: a page opens once, and Back never empties the stack. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class NavGuardTest {
    @get:Rule val compose = createComposeRule()

    private lateinit var nav: NavHostController

    private fun host() = compose.setContent {
        nav = rememberNavController()
        NavHost(nav, startDestination = "main") {
            composable("main") { Button(onClick = { nav.open("page"); nav.open("page") }) { Text("Open twice") } }
            composable("page") { Button(onClick = { nav.back(); nav.back() }) { Text("Back twice") } }
        }
    }

    private fun routes() = nav.currentBackStack.value.mapNotNull { it.destination.route }

    @Test
    fun `two quick taps open the page once`() {
        host()
        compose.onNodeWithText("Open twice").performClick()
        compose.waitForIdle()
        assertEquals(listOf("main", "page"), routes().filter { it != nav.graph.route })
    }

    @Test
    fun `two quick Backs go back once and keep the first page`() {
        host()
        compose.onNodeWithText("Open twice").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Back twice").performClick()
        compose.waitForIdle()
        assertEquals(listOf("main"), routes().filter { it != nav.graph.route })
        compose.onNodeWithText("Open twice").assertExists()
    }
}
