package audio.own.podcastplayer.podcasts

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import audio.own.core.designsystem.theme.AppBrand
import audio.own.core.designsystem.theme.LocalPalette
import audio.own.core.designsystem.theme.LocalReduceMotion
import audio.own.core.designsystem.theme.Tokens
import audio.own.podcastplayer.R
import audio.own.podcastplayer.ui.asHeading
import java.net.URI

/** Where an own.audio server's web app is, for the guide's link. */
object OwnAudioWeb {
    /**
     * The web app of the own.audio server added with [host]: the hosted API's is on its own
     * host, a server someone runs serves it at its own address. Null for an address without a host.
     */
    fun address(host: String): String? {
        val name = runCatching { URI(host.trim()).host }.getOrNull()?.lowercase() ?: return null
        return when (name) {
            "api.own.audio" -> "https://app.own.audio"
            else -> host.trim().trimEnd('/')
        }
    }

    /** The page of the web app where a show is followed. */
    fun followPage(web: String): String = "${web.trimEnd('/')}/podcasts/add"

    /** The web app's host, as the guide names it. */
    fun name(web: String): String = runCatching { URI(web).host }.getOrNull() ?: web
}

/**
 * What to do with no shows followed: find one or add its feed, and, with an own.audio server,
 * that its web app does the same. Shown, lit up, where New Episodes would be.
 */
@Composable
fun FollowShowsGuide(web: String?, onFindShow: () -> Unit, onAddFeed: () -> Unit, modifier: Modifier = Modifier) {
    val palette = LocalPalette.current
    val links = LocalUriHandler.current
    val shape = RoundedCornerShape(AppBrand.radii.miniPlayer)
    val glow = if (LocalReduceMotion.current) {
        0f
    } else {
        rememberInfiniteTransition(label = "glow")
            .animateFloat(0f, 1f, infiniteRepeatable(tween(1200), RepeatMode.Reverse), label = "glow").value
    }
    // On a tablet the card keeps a readable width, in the middle.
    Box(modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
        Column(
            Modifier
                .widthIn(max = 640.dp)
                .fillMaxWidth()
                .background(palette.accent.copy(alpha = 0.08f), shape)
                .border(BorderStroke(1.5.dp, palette.accent.copy(alpha = 0.5f)), shape)
                .padding(Tokens.Spacing.lg),
            verticalArrangement = Arrangement.spacedBy(Tokens.Spacing.md),
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(Tokens.Spacing.sm), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.Mic, contentDescription = null, tint = palette.accent)
                Text(
                    stringResource(R.string.follow_first_show),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.accent,
                    modifier = Modifier.asHeading(),
                )
            }
            Text(stringResource(R.string.follow_first_show_text), style = MaterialTheme.typography.bodyMedium)
            Button(
                onClick = onFindShow,
                colors = ButtonDefaults.buttonColors(containerColor = palette.accent),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = Tokens.minTarget)
                    .shadow(12.dp * glow, ButtonDefaults.shape, ambientColor = palette.accent, spotColor = palette.accent),
            ) {
                Icon(Icons.Filled.Search, contentDescription = null, modifier = Modifier.size(18.dp))
                Text(stringResource(R.string.find_a_show), fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = Tokens.Spacing.xs))
            }
            OutlinedButton(onClick = onAddFeed, modifier = Modifier.fillMaxWidth().heightIn(min = Tokens.minTarget)) {
                Icon(Icons.Filled.Link, contentDescription = null, modifier = Modifier.size(18.dp))
                Text(stringResource(R.string.add_feed_by_address), modifier = Modifier.padding(start = Tokens.Spacing.xs))
            }
            if (web != null) {
                val name = OwnAudioWeb.name(web)
                Text(stringResource(R.string.follow_on_web, name), style = MaterialTheme.typography.bodySmall, color = palette.muted)
                TextButton(onClick = { runCatching { links.openUri(OwnAudioWeb.followPage(web)) } }) {
                    Icon(Icons.Filled.Language, contentDescription = null, modifier = Modifier.size(18.dp))
                    Text(stringResource(R.string.open_web, name), style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(start = Tokens.Spacing.xs))
                }
            }
        }
    }
}
