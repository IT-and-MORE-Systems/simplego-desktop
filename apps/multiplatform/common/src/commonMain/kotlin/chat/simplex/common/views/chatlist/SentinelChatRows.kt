package chat.simplex.common.views.chatlist

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import chat.simplex.common.model.*
import chat.simplex.common.ui.theme.*
import chat.simplex.common.views.helpers.ProfileImage
import chat.simplex.res.*
import dev.icerock.moko.resources.compose.stringResource

/**
 * SENTINEL X: true inside the chat list of the approved design (Android). The upstream rows
 * ([ChatPreviewView], [ContactRequestView], [ContactConnectionView]) and the Android row
 * layout then draw the rows of the design; everywhere else (archived contacts, the desktop)
 * they stay as upstream. Click, long press and the row menus stay the upstream ones.
 */
val LocalSentinelChatRows = staticCompositionLocalOf { false }

/** Padding of one row of the design: 72 dp high with the 48 dp disc; the separators span the whole list width. */
val SentinelChatRowPadding = PaddingValues(vertical = 12.dp)

/** The style of the one preview line: 14 sp, secondary text. */
@Composable
fun sentinelPreviewStyle(): TextStyle = sentinelTextStyle(14f, sentinelPalette().secondary, lineHeight = 1.3f)

/**
 * One row of the chat list design (Main.dc.html): a 48 dp disc, the name and one line of preview,
 * on the right the time and, if there are unread messages, the gold badge below it.
 */
@Composable
fun SentinelChatRowLayout(
  disc: @Composable () -> Unit,
  name: String,
  time: String?,
  unread: String?,
  unreadMuted: Boolean,
  preview: @Composable () -> Unit,
) {
  val palette = sentinelPalette()
  Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
    disc()
    Spacer(Modifier.width(14.dp))
    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
      Text(name, style = sentinelTextStyle(16f, palette.text, FontWeight.SemiBold, lineHeight = 1.3f), maxLines = 1, overflow = TextOverflow.Ellipsis)
      Box(Modifier.fillMaxWidth()) { preview() }
    }
    if (time == null && unread == null) return@Row
    Spacer(Modifier.width(14.dp))
    Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(6.dp)) {
      if (time != null) Text(time, style = sentinelTextStyle(12f, palette.secondary, lineHeight = 1.3f), maxLines = 1)
      if (unread != null) {
        Box(
          Modifier
            .defaultMinSize(minWidth = 20.dp)
            .height(20.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(if (unreadMuted) palette.secondary else palette.goldFill)
            .padding(horizontal = 6.dp),
          contentAlignment = Alignment.Center
        ) {
          Text(unread, style = sentinelTextStyle(12f, palette.onGold, FontWeight.SemiBold, align = TextAlign.Center), maxLines = 1)
        }
      }
    }
  }
}

/**
 * The vault ("Tresor"): the private notes of upstream, renamed, with a 48 dp Leuchtring and no
 * time (Main.dc.html; folders and the vault design come with B18).
 */
@Composable
fun SentinelVaultRow() {
  SentinelChatRowLayout(
    disc = { Leuchtring(SentinelIcons.Vault, 48.dp, iconSize = 22.dp) },
    name = stringResource(MR.strings.sx_vault),
    time = null,
    unread = null,
    unreadMuted = false,
  ) {
    SentinelPreviewText(stringResource(MR.strings.sx_vault_preview))
  }
}

/** One plain preview line, for the texts that are not messages. */
@Composable
fun SentinelPreviewText(text: String, color: Color = Color.Unspecified) {
  val style = sentinelPreviewStyle()
  Text(text, style = if (color == Color.Unspecified) style else style.copy(color = color), maxLines = 1, overflow = TextOverflow.Ellipsis)
}

/** The disc of a chat: its picture if it has one, else gold initials (avatars keep plain discs). */
@Composable
fun SentinelChatDisc(chatInfo: ChatInfo) {
  val image = when (chatInfo) {
    is ChatInfo.Direct, is ChatInfo.Group, is ChatInfo.ContactRequest -> chatInfo.image
    else -> null
  }
  SentinelDisc(icon = null, initials = sentinelInitials(chatInfo.chatViewName), image = image)
}

@Composable
fun SentinelDisc(icon: SentinelIcon?, initials: String?, image: String? = null, size: Float = 48f, initialsSize: Float = 18f) {
  val palette = sentinelPalette()
  if (image != null) {
    ProfileImage(size = size.dp, image = image)
    return
  }
  Box(Modifier.size(size.dp).clip(CircleShape).background(palette.disc), contentAlignment = Alignment.Center) {
    if (icon != null) {
      SentinelIconView(icon, 22.dp, palette.gold)
    } else if (initials != null) {
      Text(initials, style = sentinelTextStyle(initialsSize, palette.gold, FontWeight.SemiBold, SpaceGrotesk, align = TextAlign.Center))
    }
  }
}

/** The support request shows its initial like a contact; any other pending connection the link symbol. */
@Composable
private fun SentinelConnectionDisc(connection: PendingContactConnection) {
  if (connection.pccConnId == SentinelSupport.pendingConnectionId.value || connection.localAlias == SentinelSupport.LOCAL_NAME) {
    SentinelDisc(icon = null, initials = sentinelInitials(connection.displayName))
  } else {
    SentinelDisc(icon = SentinelIcons.Link, initials = null)
  }
}

/** The first letter of a name, upper case; empty for a name without letters or digits. */
fun sentinelInitials(name: String): String {
  val first = name.trim().firstOrNull { it.isLetterOrDigit() } ?: return ""
  return first.uppercase()
}

@Composable
fun SentinelContactRequestRow(contactRequest: ChatInfo.ContactRequest) {
  SentinelChatRowLayout(
    disc = { SentinelChatDisc(contactRequest) },
    name = contactRequest.chatViewName,
    time = getTimestampText(contactRequest.contactRequest.updatedAt),
    unread = null,
    unreadMuted = false,
  ) {
    SentinelPreviewText(stringResource(MR.strings.contact_wants_to_connect_with_you), sentinelPalette().gold)
  }
}

@Composable
fun SentinelContactConnectionRow(contactConnection: PendingContactConnection) {
  val support = contactConnection.pccConnId == SentinelSupport.pendingConnectionId.value
  SentinelChatRowLayout(
    disc = { SentinelConnectionDisc(contactConnection) },
    name = contactConnection.displayName,
    time = getTimestampText(contactConnection.updatedAt),
    unread = null,
    unreadMuted = false,
  ) {
    SentinelPreviewText(if (support) stringResource(MR.strings.sx_support_waiting) else contactConnection.description)
  }
}
