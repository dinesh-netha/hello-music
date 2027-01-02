package com.music.hellomusic.ui.tv.dialogs

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Equalizer
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.music.hellomusic.data.listentogether.JamInviteLink
import com.music.hellomusic.data.listentogether.ListenTogether
import com.music.hellomusic.data.settings.AppSettings
import com.music.hellomusic.ui.MainViewModel
import com.music.hellomusic.ui.tv.OfferedLanguages
import com.music.hellomusic.ui.tv.activeLanguages
import com.music.hellomusic.ui.tv.auth.TvQrCodeView
import com.music.hellomusic.ui.tv.components.TvArtwork
import com.music.hellomusic.ui.tv.components.TvDialog
import com.music.hellomusic.ui.tv.components.TvDialogButton
import com.music.hellomusic.ui.tv.components.TvListRow
import com.music.hellomusic.ui.tv.components.TvTextField
import com.music.hellomusic.ui.tv.components.tvInitialFocus
import com.music.hellomusic.ui.tv.theme.TvGlass
import com.music.hellomusic.ui.tv.theme.TvType
import kotlinx.coroutines.launch

private enum class ProfileSheet { Menu, Party, Languages, Equalizer }

/** Behind the profile picture: the account, and what belongs to a listener rather than to a page. */
@Composable
fun TvProfileMenu(
    viewModel: MainViewModel,
    onDismiss: () -> Unit,
    onOpenAccount: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    var sheet by remember { mutableStateOf(ProfileSheet.Menu) }
    when (sheet) {
        ProfileSheet.Party -> TvListenTogetherDialog(onDismiss)
        ProfileSheet.Languages -> TvMusicLanguagesDialog(onDismiss)
        ProfileSheet.Equalizer -> TvEqualizerDialog(onDismiss = onDismiss)
        ProfileSheet.Menu -> {
            val signedIn by viewModel.signedIn.collectAsState()
            val account by viewModel.account.collectAsState()
            val party by ListenTogether.state.collectAsState()
            val chosen by AppSettings.musicLanguages.collectAsState()
            val equalizer by AppSettings.equalizerEnabled.collectAsState()
            TvDialog(
                title = account?.name?.takeIf { signedIn && it.isNotBlank() } ?: "Your Profile",
                onDismissRequest = onDismiss,
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    TvListRow(
                        title = if (signedIn) "Account & Profiles" else "Sign In",
                        trailingIcon = Icons.Rounded.Person,
                        modifier = Modifier.tvInitialFocus(),
                        onClick = {
                            onDismiss()
                            onOpenAccount()
                        },
                    )
                    TvListRow(
                        title = "Listen Together",
                        value = if (party.inParty) "${party.members.size} Listening" else null,
                        trailingIcon = Icons.Rounded.Groups,
                        onClick = { sheet = ProfileSheet.Party },
                    )
                    TvListRow(
                        title = "Music Languages",
                        value = activeLanguages(chosen).let { if (it.size > 2) "${it.size} Languages" else it.joinToString(", ") },
                        trailingIcon = Icons.Rounded.Language,
                        onClick = { sheet = ProfileSheet.Languages },
                    )
                    TvListRow(
                        title = "Equalizer",
                        value = if (equalizer) "On" else "Off",
                        trailingIcon = Icons.Rounded.Equalizer,
                        onClick = { sheet = ProfileSheet.Equalizer },
                    )
                    TvListRow(
                        title = "Settings",
                        trailingIcon = Icons.Rounded.Settings,
                        onClick = {
                            onDismiss()
                            onOpenSettings()
                        },
                    )
                }
            }
        }
    }
}

/** The languages Browse and Videos bring music in; up to four at once. */
@Composable
fun TvMusicLanguagesDialog(onDismiss: () -> Unit) {
    val saved by AppSettings.musicLanguages.collectAsState()
    val chosen = activeLanguages(saved)
    TvDialog(
        title = "Music Languages",
        message = "Browse and Videos bring you hits in up to four languages.",
        onDismissRequest = onDismiss,
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxWidth().heightIn(max = 288.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            items(OfferedLanguages, key = { it }) { language ->
                val on = language in chosen
                TvListRow(
                    title = language,
                    trailingIcon = if (on) Icons.Rounded.Check else null,
                    enabled = on || chosen.size < 4,
                    modifier = Modifier.tvInitialFocus(language == chosen.first()),
                    onClick = {
                        val next = if (on) chosen - language else chosen + language
                        // There is always at least one: none would mean the defaults again.
                        if (next.isNotEmpty() && next.size <= 4) {
                            // Languages picked elsewhere that the TV doesn't list are kept.
                            AppSettings.setMusicLanguages((saved - OfferedLanguages.toSet()) + next)
                        }
                    },
                )
            }
        }
        Spacer(modifier = Modifier.size(14.dp))
        TvDialogButton(text = "Done", onClick = onDismiss)
    }
}

/** Listen Together from the sofa: start a party others join by code or camera, or join theirs. */
@Composable
fun TvListenTogetherDialog(onDismiss: () -> Unit) {
    val party by ListenTogether.state.collectAsState()
    val scope = rememberCoroutineScope()
    var working by remember { mutableStateOf(false) }
    var joining by remember { mutableStateOf(false) }
    var code by remember { mutableStateOf("") }
    var failure by remember { mutableStateOf<String?>(null) }
    fun run(action: suspend () -> Result<*>) {
        if (working) return
        working = true
        failure = null
        scope.launch {
            failure = action().exceptionOrNull()?.let { it.message ?: "Couldn’t reach Listen Together. Try again." }
            working = false
        }
    }

    val partyCode = party.code
    when {
        partyCode != null -> TvDialog(
            title = "Listening Together",
            message = failure ?: party.error ?: when {
                party.controlsLocked -> "The host is choosing the music."
                else -> "Scan with a phone, or enter the code in Hello Music."
            },
            width = 560.dp,
            onDismissRequest = onDismiss,
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(28.dp), verticalAlignment = Alignment.Top) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    TvQrCodeView(content = JamInviteLink.url(partyCode))
                    Text(
                        text = partyCode,
                        style = TvType.Title.copy(letterSpacing = 3.sp, fontWeight = FontWeight.W700),
                        color = TvGlass.TextPrimary,
                        modifier = Modifier.padding(top = 9.dp),
                    )
                }
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                    party.members.forEach { member ->
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            TvArtwork(url = member.avatarUrl, px = 128, shape = CircleShape, modifier = Modifier.size(30.dp))
                            Column {
                                Text(
                                    text = member.displayName.ifBlank { "Listener" },
                                    style = TvType.Body,
                                    color = TvGlass.TextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                val note = listOfNotNull(
                                    "Host".takeIf { member.isHost },
                                    "Reconnecting".takeIf { !member.connected },
                                ).joinToString(" · ")
                                if (note.isNotEmpty()) Text(note, style = TvType.Caption, color = TvGlass.TextSecondary)
                            }
                        }
                    }
                    Text(
                        text = "${party.members.size} of ${party.maxMembers}",
                        style = TvType.Caption,
                        color = TvGlass.TextSecondary,
                    )
                }
            }
            Spacer(modifier = Modifier.size(20.dp))
            TvDialogButton(text = "Done", onClick = onDismiss, initialFocus = true)
            Spacer(modifier = Modifier.size(6.dp))
            TvDialogButton(
                text = if (working) "Leaving…" else "Leave",
                enabled = !working,
                onClick = { run { runCatching { ListenTogether.leaveParty() } } },
            )
        }

        !ListenTogether.canJoin() -> TvDialog(
            title = "Listen Together",
            message = "Sign in from your profile first, so the others can see who’s listening.",
            onDismissRequest = onDismiss,
        ) {
            TvDialogButton(text = "OK", onClick = onDismiss, initialFocus = true)
        }

        !ListenTogether.hasServer -> TvDialog(
            title = "Listen Together",
            message = "This build has no Listen Together server set up.",
            onDismissRequest = onDismiss,
        ) {
            TvDialogButton(text = "OK", onClick = onDismiss, initialFocus = true)
        }

        joining -> TvDialog(
            title = "Join",
            message = failure ?: "Enter the code shown on the other device.",
            onDismissRequest = { joining = false },
        ) {
            val join = { if (code.isNotBlank()) run { ListenTogether.joinParty(code.trim().uppercase()) } }
            TvTextField(
                value = code,
                onValueChange = { code = it.uppercase() },
                placeholder = "Code",
                capitalization = KeyboardCapitalization.Characters,
                imeAction = ImeAction.Go,
                onImeAction = join,
                modifier = Modifier.tvInitialFocus(),
            )
            Spacer(modifier = Modifier.size(16.dp))
            TvDialogButton(text = if (working) "Joining…" else "Join", enabled = code.isNotBlank() && !working, onClick = join)
            Spacer(modifier = Modifier.size(6.dp))
            TvDialogButton(text = "Cancel", onClick = { joining = false })
        }

        else -> TvDialog(
            title = "Listen Together",
            message = failure ?: "Everyone hears the same song at the same moment, each on their own device.",
            onDismissRequest = onDismiss,
        ) {
            TvDialogButton(
                text = if (working) "Starting…" else "Start Listening Together",
                enabled = !working,
                onClick = { run { ListenTogether.createParty() } },
                initialFocus = true,
            )
            Spacer(modifier = Modifier.size(6.dp))
            TvDialogButton(text = "Join with a Code", enabled = !working, onClick = { failure = null; joining = true })
        }
    }
}
