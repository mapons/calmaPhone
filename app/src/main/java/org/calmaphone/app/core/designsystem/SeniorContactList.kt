package org.calmaphone.app.core.designsystem

import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import org.calmaphone.app.R
import org.calmaphone.app.core.data.ContactModel
import org.calmaphone.app.core.data.ContactsLoadResult
import org.calmaphone.app.core.data.SeniorContactEntry
import org.calmaphone.app.core.theme.PrimaryBlueLight
import org.calmaphone.app.core.theme.Spacing
import org.calmaphone.app.core.theme.TextPrimary
import org.calmaphone.app.core.theme.TextSecondary
import org.calmaphone.app.core.theme.TextSize
import org.calmaphone.app.core.theme.TouchTarget
import org.calmaphone.app.core.theme.WarningAmber

/**
 * Returns the first letter of a name capitalized for indexing/filtering (F-06, S-05),
 * or null if the name starts with a non-letter character.
 */
fun contactInitial(name: String): String? =
    name.trim().firstOrNull()?.takeIf { it.isLetter() }?.uppercaseChar()?.toString()

/**
 * Letter filter strip allowing seniors to jump to contacts by initial without typing.
 */
@Composable
fun InitialFilterStrip(
    initials: List<String>,
    selected: String?,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    // T-213 R-04: the strip overflows on most phones and a half-cut chip was the only hint.
    // An edge fade on whichever side holds more letters makes the overflow legible.
    val rowState = rememberLazyListState()
    LazyRow(
        state = rowState,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = modifier
            .fillMaxWidth()
            .graphicsLayer { alpha = 0.99f } // own layer, so DstIn blending stays inside the strip
            .drawWithContent {
                drawContent()
                val fade = 28.dp.toPx()
                if (rowState.canScrollForward) {
                    drawRect(
                        brush = Brush.horizontalGradient(
                            0f to Color.Black, 1f to Color.Transparent,
                            startX = size.width - fade, endX = size.width
                        ),
                        blendMode = BlendMode.DstIn
                    )
                }
                if (rowState.canScrollBackward) {
                    drawRect(
                        brush = Brush.horizontalGradient(
                            0f to Color.Transparent, 1f to Color.Black,
                            startX = 0f, endX = fade
                        ),
                        blendMode = BlendMode.DstIn
                    )
                }
            }
    ) {
        items(initials, key = { it }) { letter ->
            val isSelected = letter == selected
            Elevated3DButton(
                onClick = { onSelect(letter) },
                style = if (isSelected) Button3DStyle.Success else Button3DStyle.Surface,
                height = TouchTarget.minimum,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.width(TouchTarget.minimum)
            ) {
                Text(
                    text = letter,
                    fontSize = TextSize.label,
                    fontWeight = FontWeight.Black,
                    color = if (isSelected) Color.White else contentColorFor3DStyle(Button3DStyle.Surface)
                )
            }
        }
    }
}

/**
 * Standard 3D contact card row with large avatar, bold name, starred indicator,
 * phone number, and an optional per-screen trailing action slot.
 */
@Composable
fun SeniorContactCard(
    name: String,
    phoneNumber: String,
    photoUri: Uri?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    isStarred: Boolean = false,
    actionSlot: (@Composable () -> Unit)? = null
) {
    // T-214 (P-14): at least the hero height, and taller when the name or the number needs a
    // second line. Fixed at the hero height with one line each, a 320 dp-wide phone showed
    // "Antoni..." and "+34 623 4...": the two things the senior reads to choose who to call.
    SeniorCard(
        modifier = modifier,
        onClick = onClick,
        shape = RoundedCornerShape(22.dp)
    ) {
        BoxWithConstraints {
        // Narrow card (320 dp phones): a smaller avatar leaves the name room for a whole word.
        val avatarSize = if (maxWidth < 280.dp) 44.dp else 58.dp
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = TouchTarget.hero - Spacing.sm * 2)
        ) {
            Box(
                modifier = Modifier
                    .size(avatarSize)
                    .clip(CircleShape)
                    .background(Color(0xFF2563EB).copy(alpha = 0.25f))
                    .border(1.dp, Color(0xFF2563EB).copy(alpha = 0.5f), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                if (photoUri != null) {
                    AsyncImage(
                        model = photoUri,
                        contentDescription = name,
                        modifier = Modifier
                            .size(avatarSize)
                            .clip(CircleShape),
                        contentScale = ContentScale.Crop
                    )
                } else {
                    val initials = name.trim().take(1).uppercase()
                    if (initials.isNotEmpty()) {
                        Text(
                            text = initials,
                            color = Color.White,
                            fontSize = 24.sp,
                            fontWeight = FontWeight.Bold
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Default.Person,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(30.dp)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (isStarred) {
                        Icon(
                            imageVector = Icons.Default.Star,
                            contentDescription = stringResource(R.string.contact_favourite),
                            tint = WarningAmber,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                    }
                    Text(
                        text = name,
                        color = TextPrimary,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = phoneNumber,
                    color = TextSecondary,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            if (actionSlot != null) {
                Spacer(modifier = Modifier.width(8.dp))
                actionSlot()
            }
        }
        }
    }
}

/**
 * One shared contact list composable (S-05, AR-02, T-201).
 * Unifies Loading, Error, Empty, and Success states across Dialer, ContactsApp, CalmaWA, and Admin.
 */
@Composable
fun <T : SeniorContactEntry> SeniorContactList(
    items: List<T>,
    onItemClick: (T) -> Unit,
    modifier: Modifier = Modifier,
    isLoading: Boolean = false,
    errorMessage: String? = null,
    emptyMessage: String = stringResource(R.string.no_contacts_found),
    initials: List<String> = emptyList(),
    selectedInitial: String? = null,
    onInitialSelect: ((String?) -> Unit)? = null,
    listState: LazyListState = rememberLazyListState(),
    actionSlot: (@Composable (T) -> Unit)? = null
) {
    Box(modifier = modifier) {
        when {
            isLoading -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(32.dp),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(
                        color = PrimaryBlueLight,
                        modifier = Modifier.size(48.dp)
                    )
                }
            }
            errorMessage != null -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(32.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = errorMessage,
                        color = TextSecondary,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center
                    )
                }
            }
            items.isEmpty() -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(32.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = emptyMessage,
                        color = TextSecondary,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center
                    )
                }
            }
            else -> {
                Column(modifier = Modifier.fillMaxSize()) {
                    if (initials.size > 1 && onInitialSelect != null) {
                        InitialFilterStrip(
                            initials = initials,
                            selected = selectedInitial,
                            onSelect = { letter ->
                                onInitialSelect(if (selectedInitial == letter) null else letter)
                            }
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                    }

                    LazyColumn(
                        state = listState,
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier
                            .fillMaxSize()
                            .scrollIndicator(listState)
                    ) {
                        items(items, key = { "${it.id}|${it.phoneNumber}" }) { item ->
                            SeniorContactCard(
                                name = item.name,
                                phoneNumber = item.phoneNumber,
                                photoUri = item.photoUri,
                                isStarred = item.isStarred,
                                onClick = { onItemClick(item) },
                                actionSlot = actionSlot?.let { slot -> { slot(item) } }
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Overload of [SeniorContactList] directly taking a [ContactsLoadResult].
 */
@Composable
fun SeniorContactList(
    loadResult: ContactsLoadResult,
    onContactClick: (ContactModel) -> Unit,
    modifier: Modifier = Modifier,
    emptyMessage: String = stringResource(R.string.no_contacts_found),
    initials: List<String> = emptyList(),
    selectedInitial: String? = null,
    onInitialSelect: ((String?) -> Unit)? = null,
    listState: LazyListState = rememberLazyListState(),
    actionSlot: (@Composable (ContactModel) -> Unit)? = null
) {
    when (loadResult) {
        is ContactsLoadResult.Loading -> {
            SeniorContactList(
                items = emptyList<ContactModel>(),
                onItemClick = onContactClick,
                modifier = modifier,
                isLoading = true
            )
        }
        is ContactsLoadResult.Error -> {
            val errorText = if (loadResult.isPermissionMissing) {
                stringResource(R.string.permission_missing_ask_family)
            } else {
                stringResource(R.string.contacts_error_loading)
            }
            SeniorContactList(
                items = emptyList<ContactModel>(),
                onItemClick = onContactClick,
                modifier = modifier,
                errorMessage = errorText
            )
        }
        is ContactsLoadResult.Empty -> {
            SeniorContactList(
                items = emptyList<ContactModel>(),
                onItemClick = onContactClick,
                modifier = modifier,
                emptyMessage = emptyMessage
            )
        }
        is ContactsLoadResult.Data -> {
            SeniorContactList(
                items = loadResult.contacts,
                onItemClick = onContactClick,
                modifier = modifier,
                emptyMessage = emptyMessage,
                initials = initials,
                selectedInitial = selectedInitial,
                onInitialSelect = onInitialSelect,
                listState = listState,
                actionSlot = actionSlot
            )
        }
    }
}
