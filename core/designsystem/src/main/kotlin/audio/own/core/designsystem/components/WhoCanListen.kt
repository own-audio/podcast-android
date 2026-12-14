package audio.own.core.designsystem.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import audio.own.core.designsystem.theme.LocalPalette
import audio.own.core.designsystem.theme.Tokens
import audio.own.core.strings.R
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.launch

/** One member the family admin can let listen or not. */
data class ListenerChoice(
    val id: String,
    val name: String,
    /** Their rules open part of it to them, not all: shown, and unticked until chosen. */
    val some: Boolean,
)

/**
 * What the sheet shows and how it saves: [save] gets the ids of the members ticked. Built by
 * each app from the server's answer; the sheet knows nothing of the server.
 */
class ListenerChoices(
    val choices: List<ListenerChoice>,
    /** Ticked when the sheet opens. */
    val allowed: Set<String>,
    /** How many items it applies to (an album's songs, one book, one show). */
    val itemCount: Int,
    /** Saving shares the admin's own items in it first. */
    val sharesFirst: Boolean,
    val save: suspend (Set<String>) -> Unit,
)

/**
 * Who Can Listen: a family admin chooses which members may hear an album, an artist, a book or a
 * show. A tick each, Everyone and Nobody, Save. [load] runs when the sheet opens; [onSaved] after
 * a save went through, and the sheet closes.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WhoCanListenSheet(
    title: String,
    load: suspend () -> ListenerChoices,
    onDismiss: () -> Unit,
    onSaved: () -> Unit,
) {
    val palette = LocalPalette.current
    val scope = rememberCoroutineScope()
    var loaded by remember { mutableStateOf<ListenerChoices?>(null) }
    var failedToLoad by remember { mutableStateOf<Throwable?>(null) }
    var attempt by remember { mutableStateOf(0) }
    var picked by remember { mutableStateOf(emptySet<String>()) }
    var saving by remember { mutableStateOf(false) }
    var failedToSave by remember { mutableStateOf(false) }

    LaunchedEffect(attempt) {
        failedToLoad = null
        try {
            val choices = load()
            picked = choices.allowed
            loaded = choices
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            failedToLoad = e
        }
    }

    ModalBottomSheet(onDismissRequest = { if (!saving) onDismiss() }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().padding(bottom = Tokens.Spacing.xl)) {
            Column(Modifier.padding(horizontal = Tokens.Spacing.screenEdge, vertical = Tokens.Spacing.sm), verticalArrangement = Arrangement.spacedBy(Tokens.Spacing.xs)) {
                Text(stringResource(R.string.who_can_listen), style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() })
                Text(title, style = MaterialTheme.typography.bodyMedium, color = palette.muted, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            val choices = loaded
            when {
                choices != null -> Body(choices, picked, saving, failedToSave, onPick = { picked = it })
                failedToLoad != null -> Box(Modifier.fillMaxWidth().heightIn(min = 160.dp), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(Tokens.Spacing.sm)) {
                        Text(stringResource(R.string.who_can_listen_failed), color = palette.muted)
                        TextButton(onClick = { attempt++ }) { Text(stringResource(R.string.try_again)) }
                    }
                }
                else -> Box(Modifier.fillMaxWidth().heightIn(min = 160.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            }
            Row(
                Modifier.fillMaxWidth().padding(horizontal = Tokens.Spacing.screenEdge, vertical = Tokens.Spacing.sm),
                horizontalArrangement = Arrangement.spacedBy(Tokens.Spacing.sm, Alignment.End),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(onClick = onDismiss, enabled = !saving) { Text(stringResource(R.string.cancel)) }
                Button(
                    enabled = choices != null && choices.choices.isNotEmpty() && !saving,
                    onClick = {
                        val c = choices ?: return@Button
                        saving = true
                        failedToSave = false
                        scope.launch {
                            try {
                                c.save(picked)
                                onSaved()
                                onDismiss()
                            } catch (e: CancellationException) {
                                throw e
                            } catch (_: Exception) {
                                failedToSave = true
                            } finally {
                                saving = false
                            }
                        }
                    },
                ) {
                    if (saving) CircularProgressIndicator(Modifier.heightIn(max = 18.dp), strokeWidth = 2.dp) else Text(stringResource(R.string.save))
                }
            }
        }
    }
}

@Composable
private fun Body(choices: ListenerChoices, picked: Set<String>, saving: Boolean, failedToSave: Boolean, onPick: (Set<String>) -> Unit) {
    val palette = LocalPalette.current
    if (choices.choices.isEmpty()) {
        Text(stringResource(R.string.who_can_listen_no_members), color = palette.muted, modifier = Modifier.padding(horizontal = Tokens.Spacing.screenEdge, vertical = Tokens.Spacing.md))
        return
    }
    Column(Modifier.verticalScroll(rememberScrollState())) {
        Row(Modifier.padding(horizontal = Tokens.Spacing.screenEdge - Tokens.Spacing.sm), horizontalArrangement = Arrangement.spacedBy(Tokens.Spacing.xs)) {
            TextButton(onClick = { onPick(choices.choices.map { it.id }.toSet()) }, enabled = !saving) { Text(stringResource(R.string.who_can_listen_everyone)) }
            TextButton(onClick = { onPick(emptySet()) }, enabled = !saving) { Text(stringResource(R.string.who_can_listen_nobody)) }
        }
        for (choice in choices.choices) {
            val on = choice.id in picked
            Row(
                Modifier.fillMaxWidth()
                    .toggleable(value = on, enabled = !saving, role = Role.Checkbox) { onPick(if (it) picked + choice.id else picked - choice.id) }
                    .heightIn(min = Tokens.minTarget)
                    .padding(horizontal = Tokens.Spacing.screenEdge),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Tokens.Spacing.md),
            ) {
                Checkbox(checked = on, onCheckedChange = null, enabled = !saving)
                Text(choice.name, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (choice.some) Text(stringResource(R.string.who_can_listen_some), style = MaterialTheme.typography.bodySmall, color = palette.muted)
            }
        }
        Column(Modifier.padding(horizontal = Tokens.Spacing.screenEdge, vertical = Tokens.Spacing.sm), verticalArrangement = Arrangement.spacedBy(Tokens.Spacing.xs)) {
            val footer = MaterialTheme.typography.bodySmall
            Text(pluralStringResource(R.plurals.who_can_listen_applies, choices.itemCount, choices.itemCount), style = footer, color = palette.muted)
            if (choices.sharesFirst) Text(stringResource(R.string.who_can_listen_shares_first), style = footer, color = palette.muted)
            Text(stringResource(R.string.who_can_listen_admins), style = footer, color = palette.muted)
            if (failedToSave) Text(stringResource(R.string.who_can_listen_failed), style = footer, color = MaterialTheme.colorScheme.error)
        }
    }
}
