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

/** Padding of one row of the design: 14 dp above and below, the separators span the whole list width. */
val SentinelChatRowPadding = PaddingValues(vertical = 14.dp)

/** The style of the one preview line: 14 sp, secondary text. */
@Composable
fun sentinelPreviewStyle(): TextStyle = sentinelTextStyle(14f, sentinelPalette().secondary, lineHeight = 1.3f)

/**
 * One row of the chat list design: a 48 dp disc, the name and one line of preview, the time
 * and the unread badge on the right.
 */
@Composable
fun SentinelChatRowLayout(
  disc: @Composable () -> Unit,
  name: String,
  time: String,
  unread: String?,
  unreadMuted: Boolean,
  preview: @Composable () -> Unit,
) {
  val palette = sentinelPalette()
  Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
    disc()
    Spacer(Modifier.width(14.dp))
    Column(Modifier.weight(1f)) {
      Text(name, style = sentinelTextStyle(16f, palette.text, FontWeight.SemiBold, lineHeight = 1.3f), maxLines = 1, overflow = TextOverflow.Ellipsis)
      Box(Modifier.fillMaxWidth()) { preview() }
    }
    Spacer(Modifier.width(14.dp))
    Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(6.dp)) {
      Text(time, style = sentinelTextStyle(12f, palette.secondary, lineHeight = 1.3f), maxLines = 1)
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
      } else {
        Spacer(Modifier.height(20.dp))
      }
    }
  }
}

/** One plain preview line, for the texts that are not messages. */
@Composable
fun SentinelPreviewText(text: String, color: Color = Color.Unspecified) {
  val style = sentinelPreviewStyle()
  Text(text, style = if (color == Color.Unspecified) style else style.copy(color = color), maxLines = 1, overflow = TextOverflow.Ellipsis)
}

/** The disc of a chat: its picture if it has one, else gold initials, or a gold icon for notes and the support. */
@Composable
fun SentinelChatDisc(chatInfo: ChatInfo) {
  val icon = when (chatInfo) {
    is ChatInfo.Local -> SentinelIcons.Note
    is ChatInfo.Direct -> if (chatInfo.contact.localAlias == SentinelSupport.LOCAL_NAME) SentinelIcons.Shield else null
    is ChatInfo.ContactConnection -> sentinelConnectionIcon(chatInfo.contactConnection)
    else -> null
  }
  val image = when (chatInfo) {
    is ChatInfo.Direct, is ChatInfo.Group, is ChatInfo.ContactRequest -> chatInfo.image
    else -> null
  }
  SentinelDisc(icon = icon, initials = if (icon == null) sentinelInitials(chatInfo.chatViewName) else null, image = image)
}

@Composable
fun SentinelDisc(icon: SentinelIcon?, initials: String?, image: String? = null, size: Float = 48f) {
  val palette = sentinelPalette()
  if (image != null) {
    ProfileImage(size = size.dp, image = image)
    return
  }
  Box(Modifier.size(size.dp).clip(CircleShape).background(palette.disc), contentAlignment = Alignment.Center) {
    if (icon != null) {
      SentinelIconView(icon, 22.dp, palette.gold)
    } else if (initials != null) {
      Text(initials, style = sentinelTextStyle(18f, palette.gold, FontWeight.SemiBold, SpaceGrotesk, align = TextAlign.Center))
    }
  }
}

private fun sentinelConnectionIcon(connection: PendingContactConnection): SentinelIcon =
  if (connection.pccConnId == SentinelSupport.pendingConnectionId.value || connection.localAlias == SentinelSupport.LOCAL_NAME) SentinelIcons.Shield
  else SentinelIcons.Link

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
    disc = { SentinelDisc(icon = sentinelConnectionIcon(contactConnection), initials = null) },
    name = contactConnection.displayName,
    time = getTimestampText(contactConnection.updatedAt),
    unread = null,
    unreadMuted = false,
  ) {
    SentinelPreviewText(if (support) stringResource(MR.strings.sx_support_waiting) else contactConnection.description)
  }
}
