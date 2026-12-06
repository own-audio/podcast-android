package audio.own.podcastplayer.podcasts

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import audio.own.core.designsystem.theme.LocalPalette
import audio.own.core.designsystem.theme.Tokens
import audio.own.kit.ownaudio.NarrationLanguage
import audio.own.kit.ownaudio.NarrationVoice
import audio.own.kit.ownaudio.OwnAudioClient
import audio.own.kit.ownaudio.httpStatus
import audio.own.kit.ownaudio.narrationLanguages
import audio.own.kit.ownaudio.narrationVoices
import audio.own.podcast.library.EpisodeTranslation
import audio.own.podcast.library.TranslationQuote
import audio.own.podcast.library.episodeTranslations
import audio.own.podcast.library.translateEpisode
import audio.own.podcast.library.translationQuote
import audio.own.podcastplayer.R
import audio.own.podcastplayer.app.UiText
import audio.own.podcastplayer.app.text
import audio.own.podcastplayer.app.userMessage
import audio.own.podcastplayer.ui.asHeading
import java.math.BigDecimal
import java.math.RoundingMode
import java.text.NumberFormat
import java.util.Currency
import java.util.Locale
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import audio.own.core.strings.R as SR

/**
 * Translations of one episode (own.audio's hosted service, `modules.translation`): the episode's
 * transcript translated by machine and read by an AI voice. Reading the list, the voices and a
 * quote is free; [translate] is paid from the family's credit, so only the listener's
 * confirmation ever calls it.
 */
interface EpisodeTranslator {
    suspend fun translations(): List<EpisodeTranslation>

    suspend fun languages(): List<NarrationLanguage>

    suspend fun voices(): List<NarrationVoice>

    suspend fun quote(language: String, voiceId: String): TranslationQuote

    /** [key] is the same for every attempt at one confirmation, so a repeat is never charged twice. */
    suspend fun translate(language: String, voiceId: String, key: String): EpisodeTranslation
}

class OwnAudioEpisodeTranslator(private val client: OwnAudioClient, private val episodeId: String) : EpisodeTranslator {
    override suspend fun translations() = client.episodeTranslations(episodeId)

    override suspend fun languages() = client.narrationLanguages()

    override suspend fun voices() = client.narrationVoices()

    override suspend fun quote(language: String, voiceId: String) = client.translationQuote(episodeId, language, voiceId)

    override suspend fun translate(language: String, voiceId: String, key: String) = client.translateEpisode(episodeId, language, voiceId, key)
}

object TranslationText {
    /**
     * An amount in the currency the server names, never assumed to be dollars; three decimals
     * below 10 cents. Rounded up, as the server rounds a quote: the price shown is never less.
     */
    fun price(micro: Long, currency: String, locale: Locale = Locale.getDefault()): String {
        val amount = BigDecimal.valueOf(micro, 6)
        val format = NumberFormat.getCurrencyInstance(locale)
        runCatching { format.currency = Currency.getInstance(currency.uppercase()) }
        val digits = if (amount < BigDecimal("0.1")) 3 else 2
        format.minimumFractionDigits = digits
        format.maximumFractionDigits = digits
        format.roundingMode = RoundingMode.CEILING
        return format.format(amount)
    }

    /** A language's name in the app's language, or the server's label for one the device doesn't know. */
    fun language(code: String, label: String? = null, locale: Locale = Locale.getDefault()): String {
        val name = Locale.forLanguageTag(code).getDisplayLanguage(locale)
        if (name.isBlank() || name.equals(code, ignoreCase = true)) return label?.takeIf { it.isNotBlank() } ?: code.uppercase()
        return name.replaceFirstChar { it.titlecase(locale) }
    }

    /** What the listener reads when a quote or a translation is refused. */
    fun message(error: Throwable): UiText = when (error.httpStatus) {
        402 -> UiText(R.string.summary_no_credit)
        409 -> UiText(R.string.summary_daily_limit)
        400 -> UiText(R.string.translate_refused)
        else -> error.userMessage()
    }
}

/** The Translate dialog: language, voice, the quote for them, and the confirmation. */
data class TranslateForm(
    val languages: List<NarrationLanguage> = emptyList(),
    val voices: List<NarrationVoice> = emptyList(),
    val language: String? = null,
    val voiceId: String? = null,
    val loading: Boolean = true,
    val quote: TranslationQuote? = null,
    val quoting: Boolean = false,
    val starting: Boolean = false,
    val error: UiText? = null,
    /** One key per language and voice: a repeated tap or a retry of the same choice is one charge. */
    val key: String = UUID.randomUUID().toString(),
) {
    val voicesForLanguage: List<NarrationVoice> get() = voices.filter { it.language == language }
    val canTranslate: Boolean get() = quote != null && !quoting && !starting
}

data class TranslationUi(
    val translations: List<EpisodeTranslation> = emptyList(),
    val loaded: Boolean = false,
    /** Open while the listener is choosing; null when the dialog is closed. */
    val form: TranslateForm? = null,
    /** After a confirmation: started, or the one already made. */
    val message: UiText? = null,
)

/**
 * @param sourceLanguage the transcript's language, when the feed says it: the first suggestion
 *   is another one, since the server refuses translating into the same language.
 * @param appLanguage two letters; the language suggested first.
 */
class EpisodeTranslationViewModel(
    private val translator: EpisodeTranslator,
    private val sourceLanguage: String?,
    private val appLanguage: String,
    private val pollMs: Long = POLL_MS,
) : ViewModel() {
    private val _state = MutableStateFlow(TranslationUi())
    val state: StateFlow<TranslationUi> = _state.asStateFlow()
    private var pollJob: Job? = null
    private var quoteJob: Job? = null

    init {
        follow()
    }

    /** Reads the list, and again every few seconds while one is being made. */
    private fun follow() {
        if (pollJob?.isActive == true) return
        pollJob = viewModelScope.launch {
            while (true) {
                val found = runCatching { translator.translations() }.getOrElse { if (it is CancellationException) throw it else null }
                if (found != null) _state.update { it.copy(translations = found, loaded = true) }
                if (_state.value.translations.none { it.isUnderWay }) break
                delay(pollMs)
            }
        }
    }

    fun openTranslate() {
        if (_state.value.form != null) return
        _state.update { it.copy(form = TranslateForm(), message = null) }
        viewModelScope.launch {
            try {
                val languages = translator.languages()
                val voices = translator.voices()
                val source = sourceLanguage?.take(2)?.lowercase()
                val offered = languages.filter { lang -> voices.any { it.language == lang.code } }.ifEmpty { languages }
                val language = offered.firstOrNull { it.code == appLanguage && it.code != source }?.code
                    ?: offered.firstOrNull { it.code != source }?.code
                    ?: offered.firstOrNull()?.code
                val voice = voices.firstOrNull { it.language == language }?.id
                updateForm { it.copy(languages = offered, voices = voices, language = language, voiceId = voice, loading = false) }
                quote()
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                updateForm { it.copy(loading = false, error = error.userMessage()) }
            }
        }
    }

    fun setLanguage(code: String) {
        val form = _state.value.form ?: return
        if (form.language == code || form.starting) return
        val voice = form.voices.firstOrNull { it.language == code }?.id
        updateForm { it.copy(language = code, voiceId = voice, quote = null, error = null, key = UUID.randomUUID().toString()) }
        quote()
    }

    fun setVoice(id: String) {
        val form = _state.value.form ?: return
        if (form.voiceId == id || form.starting) return
        updateForm { it.copy(voiceId = id, quote = null, error = null, key = UUID.randomUUID().toString()) }
        quote()
    }

    private fun quote() {
        quoteJob?.cancel()
        val form = _state.value.form ?: return
        val language = form.language ?: return
        val voice = form.voiceId ?: return
        updateForm { it.copy(quoting = true, quote = null, error = null) }
        quoteJob = viewModelScope.launch {
            try {
                val quote = translator.quote(language, voice)
                updateForm { if (it.language == language && it.voiceId == voice) it.copy(quote = quote, quoting = false) else it }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                updateForm { if (it.language == language && it.voiceId == voice) it.copy(quoting = false, error = TranslationText.message(error)) else it }
            }
        }
    }

    /** The paid request, only from the confirmation. */
    fun translate() {
        val form = _state.value.form ?: return
        if (!form.canTranslate) return
        val language = form.language ?: return
        val voice = form.voiceId ?: return
        updateForm { it.copy(starting = true, error = null) }
        viewModelScope.launch {
            try {
                val made = translator.translate(language, voice, form.key)
                val known = _state.value.translations.any { it.id == made.id }
                _state.update { state ->
                    state.copy(
                        translations = if (known) state.translations.map { if (it.id == made.id) made else it } else listOf(made) + state.translations,
                        form = null,
                        message = UiText(if (known) R.string.translation_already_made else R.string.translation_started),
                    )
                }
                follow()
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                updateForm { it.copy(starting = false, error = TranslationText.message(error)) }
            }
        }
    }

    fun dismissTranslate() {
        if (_state.value.form?.starting == true) return
        quoteJob?.cancel()
        _state.update { it.copy(form = null) }
    }

    private fun updateForm(change: (TranslateForm) -> TranslateForm) = _state.update { state -> state.form?.let { state.copy(form = change(it)) } ?: state }

    companion object {
        const val POLL_MS = 5_000L
    }
}

/**
 * The episode page's Translations: each one with its state, a finished one with its own play
 * button and the server's personal-use sentence, then Translate Episode. No share or download:
 * a translation is for the family's own listening.
 */
@Composable
fun EpisodeTranslationSection(
    state: TranslationUi,
    /** The translation in the player, and whether it plays. */
    currentId: String?,
    isPlaying: Boolean,
    onPlay: (EpisodeTranslation) -> Unit,
    onTranslate: () -> Unit,
    onLanguage: (String) -> Unit,
    onVoice: (String) -> Unit,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val palette = LocalPalette.current
    Column(verticalArrangement = Arrangement.spacedBy(Tokens.Spacing.sm)) {
        Text(stringResource(R.string.translations), style = MaterialTheme.typography.titleMedium, modifier = Modifier.asHeading())
        for (translation in state.translations) TranslationRow(translation, current = translation.id == currentId, playing = isPlaying, onPlay = { onPlay(translation) })
        if (state.loaded && state.translations.isEmpty()) {
            Text(stringResource(R.string.translate_explanation), style = MaterialTheme.typography.bodySmall, color = palette.muted)
        }
        state.message?.let { Text(it.text(), style = MaterialTheme.typography.bodySmall, color = palette.muted) }
        OutlinedButton(onClick = onTranslate, enabled = state.loaded, modifier = Modifier.fillMaxWidth().heightIn(min = Tokens.minTarget)) {
            Icon(Icons.Filled.Translate, contentDescription = null, modifier = Modifier.size(18.dp))
            Text(
                stringResource(if (state.translations.isEmpty()) R.string.translate_episode else R.string.translate_another),
                modifier = Modifier.padding(start = Tokens.Spacing.xs),
            )
        }
    }
    state.form?.let { TranslateDialog(it, onLanguage, onVoice, onConfirm, onDismiss) }
}

@Composable
private fun TranslationRow(translation: EpisodeTranslation, current: Boolean, playing: Boolean, onPlay: () -> Unit) {
    val palette = LocalPalette.current
    val language = TranslationText.language(translation.targetLanguage)
    Row(horizontalArrangement = Arrangement.spacedBy(Tokens.Spacing.md), verticalAlignment = Alignment.Top) {
        Box(Modifier.size(Tokens.minTarget), contentAlignment = Alignment.Center) {
            when {
                translation.isComplete -> {
                    val label = stringResource(if (current && playing) SR.string.pause else SR.string.play)
                    val name = stringResource(R.string.translation_into, language)
                    FilledTonalIconButton(onClick = onPlay, modifier = Modifier.semantics { contentDescription = "$label: $name" }) {
                        Icon(if (current && playing) Icons.Filled.Pause else Icons.Filled.PlayArrow, contentDescription = null)
                    }
                }
                translation.isUnderWay -> CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                else -> Icon(Icons.Filled.Translate, contentDescription = null, tint = palette.error)
            }
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(language, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, color = palette.foreground)
            val status = when (translation.status) {
                "translating" -> stringResource(R.string.translation_translating)
                "narrating" -> stringResource(R.string.translation_narrating)
                "assembling" -> stringResource(R.string.translation_assembling)
                EpisodeTranslation.STATUS_FAILED -> stringResource(R.string.translation_failed)
                else -> listOfNotNull(
                    stringResource(R.string.machine_translation),
                    translation.durationSecs?.let { ProgressText.clock(it * 1000L) },
                    stringResource(R.string.played).takeIf { translation.completed },
                ).joinToString(" · ")
            }
            Text(status, style = MaterialTheme.typography.bodySmall, color = if (translation.hasFailed) palette.error else palette.muted)
            if (translation.hasFailed) {
                val charged = translation.chargedPriceMicro?.takeIf { it > 0 }
                val explanation = if (charged != null) {
                    stringResource(R.string.translation_charged_partly, TranslationText.price(charged, translation.currency))
                } else {
                    stringResource(R.string.translation_not_charged)
                }
                Text(listOfNotNull(translation.error?.takeIf { it.isNotBlank() }, explanation).joinToString(" — "), style = MaterialTheme.typography.bodySmall, color = palette.muted)
            }
            // The server's sentence, as it is: the contract asks for it wherever a translation is shown.
            if (translation.isComplete) {
                Text(translation.notice.ifBlank { stringResource(R.string.translation_personal_use) }, style = MaterialTheme.typography.labelSmall, color = palette.muted)
            }
        }
    }
}

/** Language, voice and the price; Translate is the only paid tap and needs a quote first. */
@Composable
private fun TranslateDialogContent(
    form: TranslateForm,
    onLanguage: (String) -> Unit,
    onVoice: (String) -> Unit,
) {
    val palette = LocalPalette.current
    Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(Tokens.Spacing.md)) {
        Text(stringResource(R.string.translate_description), style = MaterialTheme.typography.bodyMedium)
        if (form.loading) {
            CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
            return@Column
        }
        Picker(
            label = stringResource(R.string.translate_language),
            value = form.language?.let { code -> TranslationText.language(code, form.languages.firstOrNull { it.code == code }?.label) },
            options = form.languages.map { it.code to TranslationText.language(it.code, it.label) }.sortedBy { it.second },
            onPick = onLanguage,
            enabled = !form.starting,
        )
        if (form.language != null && form.voicesForLanguage.isEmpty()) {
            Text(stringResource(R.string.translate_no_voice), style = MaterialTheme.typography.bodySmall, color = palette.muted)
        } else {
            Picker(
                label = stringResource(R.string.translate_voice),
                value = form.voicesForLanguage.firstOrNull { it.id == form.voiceId }?.let(::voiceName),
                options = form.voicesForLanguage.map { it.id to voiceName(it) },
                onPick = onVoice,
                enabled = !form.starting,
            )
        }
        val quote = form.quote
        when {
            form.quoting -> Row(horizontalArrangement = Arrangement.spacedBy(Tokens.Spacing.sm), verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                Text(stringResource(R.string.translate_pricing), style = MaterialTheme.typography.bodySmall, color = palette.muted)
            }
            quote != null -> {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(R.string.translate_price), style = MaterialTheme.typography.bodyMedium, color = palette.muted, modifier = Modifier.weight(1f))
                        Text(TranslationText.price(quote.priceMicro, quote.currency), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    }
                    Text(stringResource(R.string.translate_charge_line), style = MaterialTheme.typography.bodySmall, color = palette.muted)
                }
                Text(quote.shownNotice ?: stringResource(R.string.translation_personal_use_long), style = MaterialTheme.typography.bodySmall, color = palette.muted)
            }
        }
        form.error?.let { Text(it.text(), style = MaterialTheme.typography.bodySmall, color = palette.error) }
    }
}

private fun voiceName(voice: NarrationVoice): String = listOf(voice.displayName, voice.gender).filter { it.isNotBlank() }.joinToString(" · ")

@Composable
private fun Picker(label: String, value: String?, options: List<Pair<String, String>>, onPick: (String) -> Unit, enabled: Boolean) {
    var open by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(Tokens.Spacing.xs)) {
        Text(label, style = MaterialTheme.typography.labelLarge)
        Box {
            OutlinedButton(onClick = { open = true }, enabled = enabled && options.isNotEmpty(), modifier = Modifier.fillMaxWidth().heightIn(min = Tokens.minTarget)) {
                Text(value ?: "—", modifier = Modifier.weight(1f))
                Icon(Icons.Filled.ArrowDropDown, contentDescription = null)
            }
            DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                for ((id, name) in options) {
                    DropdownMenuItem(text = { Text(name) }, onClick = {
                        open = false
                        onPick(id)
                    })
                }
            }
        }
    }
}

@Composable
private fun TranslateDialog(form: TranslateForm, onLanguage: (String) -> Unit, onVoice: (String) -> Unit, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.translate_title)) },
        text = { TranslateDialogContent(form, onLanguage, onVoice) },
        confirmButton = {
            TextButton(onClick = onConfirm, enabled = form.canTranslate) {
                if (form.starting) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp) else Text(stringResource(R.string.translate))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss, enabled = !form.starting) { Text(stringResource(SR.string.cancel)) } },
    )
}
