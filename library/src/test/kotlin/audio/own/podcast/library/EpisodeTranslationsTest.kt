package audio.own.podcast.library

import audio.own.kit.ownaudio.OwnAudioClient
import audio.own.kit.ownaudio.TokenSession
import audio.own.kit.ownaudio.Tokens
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

private const val TRANSLATION =
    """{"id":"t1","episode_id":"e1","source_language":"en","target_language":"cs","voice_profile_id":"v1","voice_tier":"chirp3_hd","status":"complete","char_count":4200,"quoted_price_cents":31,"quoted_price_micro":305000,"charged_price_micro":298000,"currency":"USD","stream_url":"https://media.example/t1.mp3","duration_secs":1260,"duration_ms":1260000,"progress_secs":90.5,"progress_ms":90500,"completed":false,"notice":"Pro osobní poslech.","machine_translated":true,"translator":"google"}"""

class EpisodeTranslationsTest {
    private val stub = ServerStub { request ->
        when (request.method to request.url.encodedPath) {
            "GET" to "/api/v2/translation/episodes/e1" -> json("[$TRANSLATION]")
            "GET" to "/api/v2/translation/feeds/p1" -> json("""{"items":[$TRANSLATION],"next":null}""")
            "POST" to "/api/v2/translation/episodes/e1/quote" ->
                json("""{"char_count":4200,"tts_char_count":4600,"expansion":1.1,"voice_tier":"chirp3_hd","voice_tier_preview":false,"tts_audio_tokens":0,"translation_cost_cents":9,"tts_cost_cents":7,"quoted_price_cents":31,"translation_price_micro":170000,"narration_price_micro":135000,"preparation_price_micro":0,"quoted_price_micro":305000,"currency":"USD","notice":"Old English.","personal_use_notice":"Pro osobní poslech."}""")
            "POST" to "/api/v2/translation/episodes/e1" -> json(TRANSLATION.replace("\"complete\"", "\"translating\""), 201)
            "PUT" to "/api/v2/translation/episodes/t1/progress" -> json(TRANSLATION)
            else -> status(404)
        }
    }
    private val client = OwnAudioClient(stub.url, OkHttpClient(), "test", TokenSession(Tokens("a", "r", Instant.now().plusSeconds(3600))))

    @After
    fun close() = stub.close()

    @Test
    fun `lists are read as a bare list or a page`() = runBlocking {
        val list = client.episodeTranslations("e1")
        assertEquals(listOf("t1"), list.map { it.id })
        val one = list.single()
        assertTrue(one.isComplete && !one.isUnderWay && !one.hasFailed)
        assertEquals(1260, one.durationSecs)
        assertEquals(90.5, one.progressSecs, 0.0)
        assertEquals(298_000L, one.chargedPriceMicro)
        assertEquals("Pro osobní poslech.", one.notice)
        assertEquals(listOf("t1"), client.feedTranslations("p1").map { it.id })
    }

    @Test
    fun `a quote and a translation send the language and voice, and only the translation carries a key`() = runBlocking {
        val quote = client.translationQuote("e1", "cs", "v1")
        assertEquals(305_000L, quote.priceMicro)
        assertEquals("the personal-use sentence wins over the older one", "Pro osobní poslech.", quote.shownNotice)
        val made = client.translateEpisode("e1", "cs", "v1", "key-1")
        assertTrue(made.isUnderWay)

        val posts = stub.requests.filter { it.method == "POST" }
        assertEquals(2, posts.size)
        for (post in posts) {
            val body = post.text()
            assertTrue(body, body.contains("\"target_language\":\"cs\"") && body.contains("\"voice_profile_id\":\"v1\""))
            assertFalse("the server reads the source language from the transcript", body.contains("source_language"))
        }
        assertNull("a quote is free", posts[0].headers["Idempotency-Key"])
        assertEquals("key-1", posts[1].headers["Idempotency-Key"])
        assertTrue("nothing outside v2", stub.requests.none { it.url.encodedPath.startsWith("/api/v1") })
    }

    @Test
    fun `progress goes to the translation's own route, in seconds`() = runBlocking {
        client.saveTranslationProgress("t1", 125.5, completed = false)
        val put = stub.requests.single { it.method == "PUT" }
        assertEquals("/api/v2/translation/episodes/t1/progress", put.url.encodedPath)
        assertTrue(put.text(), put.text().contains("\"position_secs\":125.5") && put.text().contains("\"completed\":false"))
    }

    @Test
    fun `a translation is an episode of the same show whose id names it`() {
        val original = Episode(id = "e1", showId = "p1", title = "One", durationMs = 600_000, audioUrl = "https://pub.example/e1.mp3", transcripts = listOf(Transcript("https://pub.example/e1.vtt", "text/vtt")))
        val translation = EpisodeTranslation(id = "t1", episodeId = "e1", targetLanguage = "cs", status = "complete", durationSecs = 700, notice = "For personal listening.")
        val episode = TranslationItems.episode(original, translation, "One (Czech)")
        assertEquals("translation:t1", episode.id)
        assertEquals("p1", episode.showId)
        assertEquals("One (Czech)", episode.title)
        assertEquals(700_000L, episode.durationMs)
        assertNull("never the original's file", episode.audioUrl)
        assertTrue(episode.transcripts.isEmpty())
        assertEquals("For personal listening.", episode.description)
        assertEquals("t1", TranslationItems.translationId(episode.id))
        assertNull(TranslationItems.translationId("e1"))
        assertNull(TranslationItems.translationId("translation:"))
        assertEquals(EpisodeKey("p1", "translation:t1"), EpisodeKey.parse(episode.key.toString()))
    }
}
