package audio.own.podcastplayer.podcasts

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SameShowTest {
    @Test
    fun `one show under two feed addresses is the same show`() {
        val first = sameShowKeys("https://a.example/feed", "Fight Club", "Host")
        val second = sameShowKeys("https://b.example/rss", "fight club ", "host")
        assertTrue(first.any { it in second })
    }

    @Test
    fun `two shows of one name by different people are not`() {
        val first = sameShowKeys("https://a.example/feed", "History", "AS")
        val second = sameShowKeys("https://b.example/rss", "History", "John Harris")
        assertFalse(first.any { it in second })
    }
}
