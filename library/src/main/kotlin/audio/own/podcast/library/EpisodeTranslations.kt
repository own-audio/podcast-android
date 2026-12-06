package audio.own.podcast.library

import audio.own.kit.ownaudio.OwnAudioClient
import audio.own.kit.ownaudio.OwnAudioJson
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

// Episode translations (hosted own.audio servers with `modules.translation`), under
// `/api/v2/translation`. The server translates the transcript the feed publishes and reads it
// with an AI voice; the result is a separate piece of audio with its own position. Quotes and
// lists are free; [translateEpisode] is paid from the family's credit.

/** One translation of an episode into one language and voice, under way or finished. */
@Serializable
data class EpisodeTranslation(
    val id: String,
    val episodeId: String,
    val sourceLanguage: String = "",
    val targetLanguage: String,
    val voiceProfileId: String = "",
    /** `translating`, `narrating`, `assembling`, `complete` or `failed`. */
    val status: String,
    val charCount: Long = 0,
    val quotedPriceMicro: Long = 0,
    /** What was charged, in millionths of [currency]; null until charged. */
    val chargedPriceMicro: Long? = null,
    val currency: String = "USD",
    val error: String? = null,
    /** Set once complete; play through `playback-info` instead, which signs a fresh link. */
    val streamUrl: String? = null,
    val durationSecs: Int? = null,
    /** The family's position, shared by everyone in it. */
    val progressSecs: Double = 0.0,
    val completed: Boolean = false,
    /** The server's personal-use sentence, in the app's language; shown verbatim with the translation. */
    val notice: String = "",
    val machineTranslated: Boolean = true,
) {
    val isComplete: Boolean get() = status == STATUS_COMPLETE
    val hasFailed: Boolean get() = status == STATUS_FAILED
    val isUnderWay: Boolean get() = !isComplete && !hasFailed

    companion object {
        const val STATUS_COMPLETE = "complete"
        const val STATUS_FAILED = "failed"
    }
}

/** What a translation would cost, exact from the episode's transcript. Nothing is charged. */
@Serializable
data class TranslationQuote(
    val charCount: Long,
    /** The most the translation can charge, in millionths of [currency]. */
    val quotedPriceMicro: Long = 0,
    val quotedPriceCents: Long = 0,
    val currency: String = "USD",
    /** The older English sentence; [personalUseNotice] supersedes it. */
    val notice: String = "",
    /** The sentence the confirm step shows, in the app's language. */
    val personalUseNotice: String? = null,
    val voiceTier: String? = null,
    val voiceTierPreview: Boolean = false,
) {
    /** In micro units; a server that only sends cents is read in cents. */
    val priceMicro: Long get() = if (quotedPriceMicro > 0) quotedPriceMicro else quotedPriceCents * 10_000

    val shownNotice: String? get() = personalUseNotice?.takeIf { it.isNotBlank() } ?: notice.takeIf { it.isNotBlank() }
}

@Serializable
internal data class TranslationBody(val targetLanguage: String, val voiceProfileId: String, val sourceLanguage: String? = null)

@Serializable
internal data class TranslationProgressBody(val positionSecs: Double, val completed: Boolean)

/**
 * The family's translations of an episode, newest first. The server answers a bare list; a page
 * (`items`) is read too.
 */
suspend fun OwnAudioClient.episodeTranslations(episodeId: String): List<EpisodeTranslation> =
    translationList(raw("GET", "translation/episodes/$episodeId"))

/** Every translation of one show's episodes, from one request. */
suspend fun OwnAudioClient.feedTranslations(feedId: String): List<EpisodeTranslation> =
    translationList(raw("GET", "translation/feeds/$feedId"))

suspend fun OwnAudioClient.translationQuote(episodeId: String, targetLanguage: String, voiceId: String): TranslationQuote =
    call("POST", "translation/episodes/$episodeId/quote", TranslationQuote.serializer(), TranslationBody(targetLanguage, voiceId), TranslationBody.serializer())

/**
 * Starts the translation, paid from the family's credit; the same episode, language and voice
 * again answers the one already made, without a new charge. `402`: not enough credit.
 */
suspend fun OwnAudioClient.translateEpisode(episodeId: String, targetLanguage: String, voiceId: String, idempotencyKey: String): EpisodeTranslation =
    call(
        "POST", "translation/episodes/$episodeId", EpisodeTranslation.serializer(),
        TranslationBody(targetLanguage, voiceId), TranslationBody.serializer(), idempotencyKey = idempotencyKey,
    )

/** The family's place in a translation, by the translation's id (not the episode's). */
suspend fun OwnAudioClient.saveTranslationProgress(translationId: String, positionSecs: Double, completed: Boolean) {
    raw("PUT", "translation/episodes/$translationId/progress", jsonBody = OwnAudioJson.encodeToString(TranslationProgressBody.serializer(), TranslationProgressBody(positionSecs, completed)))
}

internal fun translationList(bytes: ByteArray): List<EpisodeTranslation> {
    val element = OwnAudioJson.parseToJsonElement(bytes.decodeToString())
    val items: JsonElement = when (element) {
        is JsonArray -> element
        is JsonObject -> element["items"] ?: JsonArray(emptyList())
        else -> JsonArray(emptyList())
    }
    return OwnAudioJson.decodeFromJsonElement(ListSerializer(EpisodeTranslation.serializer()), items)
}

/**
 * A finished translation as the player knows it: an episode of the same show whose id names the
 * translation. Its position, link and progress go to the translation's own routes, never to the
 * original episode's.
 */
object TranslationItems {
    const val PREFIX = "translation:"

    fun episodeId(translationId: String) = PREFIX + translationId

    /** The translation behind an episode id, or null for an ordinary episode. */
    fun translationId(episodeId: String): String? = episodeId.takeIf { it.startsWith(PREFIX) }?.removePrefix(PREFIX)?.takeIf { it.isNotEmpty() }

    fun isTranslation(episode: Episode) = translationId(episode.id) != null

    /**
     * The player's episode for [translation] of [original]: [title] is what the app calls it
     * (the original's title and the language), the notice stands as its show notes.
     */
    fun episode(original: Episode, translation: EpisodeTranslation, title: String) = original.copy(
        id = episodeId(translation.id),
        title = title,
        description = translation.notice.ifBlank { null },
        durationMs = translation.durationSecs?.let { it * 1000L },
        audioUrl = null,
        audioType = null,
        audioBytes = null,
        chaptersUrl = null,
        chapters = emptyList(),
        transcripts = emptyList(),
    )
}
