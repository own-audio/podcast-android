package audio.own.podcastplayer.podcasts

import audio.own.kit.ownaudio.NarrationLanguage
import audio.own.kit.ownaudio.NarrationVoice
import audio.own.kit.ownaudio.OwnAudioException
import audio.own.podcast.library.EpisodeTranslation
import audio.own.podcast.library.TranslationQuote
import audio.own.podcastplayer.R
import audio.own.podcastplayer.eventually
import audio.own.podcastplayer.mainThread
import java.util.Locale
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** A translation service that only answers; nothing here is paid, nothing reaches a server. */
private class FakeTranslator : EpisodeTranslator {
    val calls: MutableList<String> = CopyOnWriteArrayList()
    val made: MutableList<EpisodeTranslation> = CopyOnWriteArrayList()
    var refusal: Int? = null

    override suspend fun translations(): List<EpisodeTranslation> {
        calls += "list"
        return made.toList()
    }

    override suspend fun languages() = listOf(NarrationLanguage("en", "English"), NarrationLanguage("cs", "Czech"), NarrationLanguage("de", "German"), NarrationLanguage("xx", "No Voice"))

    override suspend fun voices() = listOf(
        NarrationVoice("en-1", "Aoede", "en", "female"),
        NarrationVoice("cs-1", "Jana", "cs", "female"),
        NarrationVoice("cs-2", "Petr", "cs", "male"),
        NarrationVoice("de-1", "Kore", "de", "female"),
    )

    override suspend fun quote(language: String, voiceId: String): TranslationQuote {
        calls += "quote $language $voiceId"
        refusal?.let { throw OwnAudioException.Problem(it, "refused") }
        return TranslationQuote(charCount = 4_200, quotedPriceMicro = 305_000, currency = "USD", personalUseNotice = "For personal listening.")
    }

    override suspend fun translate(language: String, voiceId: String, key: String): EpisodeTranslation {
        calls += "translate $language $voiceId $key"
        refusal?.let { throw OwnAudioException.Problem(it, "refused") }
        val existing = made.firstOrNull { it.targetLanguage == language && it.voiceProfileId == voiceId }
        if (existing != null) return existing
        return EpisodeTranslation(id = "t${made.size + 1}", episodeId = "e1", targetLanguage = language, voiceProfileId = voiceId, status = "translating").also { made += it }
    }

    fun finish(id: String) {
        val index = made.indexOfFirst { it.id == id }
        made[index] = made[index].copy(status = "complete", durationSecs = 1_260)
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class EpisodeTranslationsTest {
    private val main = mainThread()

    @Before
    fun setUp() = Dispatchers.setMain(main)

    @After
    fun tearDown() {
        Dispatchers.resetMain()
        main.close()
    }

    @Test
    fun `opening reads the list, and the dialog offers the app's language with its first voice and a free quote`() = runBlocking {
        val translator = FakeTranslator()
        val vm = EpisodeTranslationViewModel(translator, sourceLanguage = "en-US", appLanguage = "cs", pollMs = 20)
        eventually { vm.state.value.loaded }
        assertTrue(vm.state.value.translations.isEmpty())
        vm.openTranslate()
        eventually { vm.state.value.form?.quote != null }
        val form = vm.state.value.form!!
        assertEquals("a language without a voice isn't offered", listOf("en", "cs", "de"), form.languages.map { it.code })
        assertEquals("cs", form.language)
        assertEquals("cs-1", form.voiceId)
        assertEquals(listOf("cs-1", "cs-2"), form.voicesForLanguage.map { it.id })
        assertTrue(form.canTranslate)
        assertTrue("only free calls so far", translator.calls.none { it.startsWith("translate") })
    }

    @Test
    fun `an English listener of an English show is offered another language first`() = runBlocking {
        val vm = EpisodeTranslationViewModel(FakeTranslator(), sourceLanguage = "en", appLanguage = "en", pollMs = 20)
        vm.openTranslate()
        eventually { vm.state.value.form?.quote != null }
        assertEquals("cs", vm.state.value.form?.language)
    }

    @Test
    fun `changing the language or voice prices it again, under a new key`() = runBlocking {
        val translator = FakeTranslator()
        val vm = EpisodeTranslationViewModel(translator, null, "cs", pollMs = 20)
        vm.openTranslate()
        eventually { vm.state.value.form?.quote != null }
        val firstKey = vm.state.value.form!!.key
        vm.setVoice("cs-2")
        eventually { vm.state.value.form?.quote != null && vm.state.value.form?.voiceId == "cs-2" }
        vm.setLanguage("de")
        eventually { vm.state.value.form?.quote != null && vm.state.value.form?.language == "de" }
        assertEquals("de-1", vm.state.value.form?.voiceId)
        assertEquals(listOf("quote cs cs-1", "quote cs cs-2", "quote de de-1"), translator.calls.filter { it.startsWith("quote") })
        assertFalse(firstKey == vm.state.value.form!!.key)
    }

    @Test
    fun `Translate pays once, closes the dialog and follows the new one until it is ready`() = runBlocking {
        val translator = FakeTranslator()
        val vm = EpisodeTranslationViewModel(translator, null, "cs", pollMs = 20)
        vm.openTranslate()
        eventually { vm.state.value.form?.canTranslate == true }
        val key = vm.state.value.form!!.key
        vm.translate()
        vm.translate()
        eventually { vm.state.value.form == null }
        assertEquals(listOf("translate cs cs-1 $key"), translator.calls.filter { it.startsWith("translate") })
        assertEquals(R.string.translation_started, vm.state.value.message?.id)
        assertEquals(listOf("t1"), vm.state.value.translations.map { it.id })
        assertTrue(vm.state.value.translations.single().isUnderWay)

        translator.finish("t1")
        eventually { vm.state.value.translations.single().isComplete }
        val lists = translator.calls.count { it == "list" }
        Thread.sleep(150)
        assertEquals("stops asking once nothing is being made", lists, translator.calls.count { it == "list" })
    }

    @Test
    fun `the same language and voice again is the one already made, not charged twice`() = runBlocking {
        val translator = FakeTranslator()
        translator.made += EpisodeTranslation(id = "t9", episodeId = "e1", targetLanguage = "cs", voiceProfileId = "cs-1", status = "complete")
        val vm = EpisodeTranslationViewModel(translator, null, "cs", pollMs = 20)
        eventually { vm.state.value.loaded }
        vm.openTranslate()
        eventually { vm.state.value.form?.canTranslate == true }
        vm.translate()
        eventually { vm.state.value.form == null }
        assertEquals(R.string.translation_already_made, vm.state.value.message?.id)
        assertEquals(listOf("t9"), vm.state.value.translations.map { it.id })
    }

    @Test
    fun `refusals read as the family's credit, today's limit and an episode that can't be translated`() = runBlocking {
        val translator = FakeTranslator()
        val vm = EpisodeTranslationViewModel(translator, null, "cs", pollMs = 20)
        vm.openTranslate()
        eventually { vm.state.value.form?.canTranslate == true }
        for ((status, message) in listOf(402 to R.string.summary_no_credit, 409 to R.string.summary_daily_limit)) {
            translator.refusal = status
            vm.translate()
            eventually { vm.state.value.form?.error != null && vm.state.value.form?.starting == false }
            assertEquals(message, vm.state.value.form?.error?.id)
            assertNotNull("the dialog stays to try again", vm.state.value.form?.quote)
        }
        translator.refusal = 400
        vm.setVoice("cs-2")
        eventually { vm.state.value.form?.error != null && vm.state.value.form?.quoting == false }
        assertEquals(R.string.translate_refused, vm.state.value.form?.error?.id)
        assertNull(vm.state.value.form?.quote)
        assertFalse(vm.state.value.form!!.canTranslate)
        vm.dismissTranslate()
        assertNull(vm.state.value.form)
        assertTrue(vm.state.value.translations.isEmpty())
    }

    @Test
    fun `prices are in the server's currency and languages in the app's`() {
        assertEquals("$0.31", TranslationText.price(305_000, "USD", Locale.US))
        assertEquals("$0.012", TranslationText.price(12_000, "USD", Locale.US))
        assertEquals("never rounded down, never past an exact amount", "$1.10", TranslationText.price(1_100_000, "USD", Locale.US))
        assertTrue(TranslationText.price(1_500_000, "EUR", Locale.US).contains("€"))
        assertEquals("Czech", TranslationText.language("cs", "Czech", Locale.US))
        assertEquals("Čeština", TranslationText.language("cs", "Czech", Locale.forLanguageTag("cs-CZ")))
        assertEquals("a code the device doesn't know reads as the server's label", "Zed", TranslationText.language("zz", "Zed", Locale.US))
    }
}
