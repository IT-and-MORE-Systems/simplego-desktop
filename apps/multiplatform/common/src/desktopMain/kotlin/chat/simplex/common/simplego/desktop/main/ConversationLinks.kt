package chat.simplex.common.simplego.desktop.main

import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.text.ClickableText
import androidx.compose.material.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import chat.simplex.common.model.ChatController
import chat.simplex.common.model.Format
import chat.simplex.common.model.FormattedText
import chat.simplex.common.model.PrivacyChatListOpenLinksMode
import chat.simplex.common.model.parseSanitizeUri
import chat.simplex.common.ui.theme.*
import chat.simplex.common.views.helpers.parseToMarkdown
import chat.simplex.res.*
import dev.icerock.moko.resources.compose.stringResource

/** What a click on a link of the conversation does (Settings > Chats and calls > Open links from chats). */
enum class LinkClick { NOTHING, ASK, OPEN }

object ConversationLinks {
  /** Never: a link is text; Ask: a sheet asks first; Open: it opens in the system browser. */
  fun click(mode: PrivacyChatListOpenLinksMode): LinkClick = when (mode) {
    PrivacyChatListOpenLinksMode.NO -> LinkClick.NOTHING
    PrivacyChatListOpenLinksMode.ASK -> LinkClick.ASK
    PrivacyChatListOpenLinksMode.YES -> LinkClick.OPEN
  }

  /** The web links of a message: their places in the text and their targets (SimpleX links and mail addresses are not opened here). */
  fun links(parts: List<FormattedText>): List<Triple<Int, Int, String>> {
    val out = ArrayList<Triple<Int, Int, String>>()
    var pos = 0
    for (p in parts) {
      val uri = p.linkUri
      if (uri != null && p.format !is Format.SimplexLink && (uri.startsWith("http://", true) || uri.startsWith("https://", true))) {
        out.add(Triple(pos, pos + p.text.length, uri))
      }
      pos += p.text.length
    }
    return out
  }

  /**
   * "Clean links": the links of a message to be sent without their tracking parts, as upstream's
   * composer cleans them ([sanitize] gives the clean link, or null when there is nothing to remove).
   */
  fun clean(parts: List<FormattedText>, sanitize: (String) -> String?): String = buildString {
    for (p in parts) {
      when (val f = p.format) {
        is Format.Uri -> append(sanitize(p.text) ?: p.text)
        is Format.HyperLink -> {
          val s = sanitize(f.linkUri)
          append(if (s == null) p.text else if (f.showText == null) s else "[${f.showText}]($s)")
        }
        else -> append(p.text)
      }
    }
  }

  /** The text to send: cleaned when "Clean links" is on. */
  fun outgoing(text: String): String {
    if (!ChatController.appPrefs.privacySanitizeLinks.get()) return text
    val parts = parseToMarkdown(text) ?: return text
    return clean(parts) { parseSanitizeUri(it, safe = true)?.uriInfo?.sanitized }
  }
}

/** The text of a bubble; its web links gold and underlined, and clickable unless links never open. */
@Composable
internal fun BubbleText(state: MainState, text: String, style: TextStyle, plain: Boolean) {
  val mode = remember { ChatController.appPrefs.privacyChatListOpenLinks.state }.value
  val click = ConversationLinks.click(mode)
  val links = remember(text, plain) { if (plain) emptyList() else parseToMarkdown(text)?.let { ConversationLinks.links(it) }.orEmpty() }
  if (links.isEmpty()) {
    Text(text, style = style)
    return
  }
  val annotated: AnnotatedString = remember(text, links) {
    buildAnnotatedString {
      append(text)
      for ((start, end, uri) in links) {
        addStyle(SpanStyle(color = SimpleGo.GoldLight, textDecoration = TextDecoration.Underline), start, end)
        addStringAnnotation(LINK_TAG, uri, start, end)
      }
    }
  }
  if (click == LinkClick.NOTHING) {
    Text(annotated, style = style)
    return
  }
  val uriHandler = LocalUriHandler.current
  ClickableText(annotated, style = style, overflow = TextOverflow.Clip) { offset ->
    val uri = annotated.getStringAnnotations(LINK_TAG, offset, offset).firstOrNull()?.item ?: return@ClickableText
    when (click) {
      LinkClick.ASK -> state.linkAsk = uri
      LinkClick.OPEN -> try {
        uriHandler.openUri(uri)
      } catch (e: Exception) {
        // no browser: nothing to open
      }
      LinkClick.NOTHING -> {}
    }
  }
}

private const val LINK_TAG = "simplego-link"

/** "Open links from chats: Ask": the link and whether to open it. */
@Composable
internal fun BoxScope.LinkAskSheet(state: MainState) {
  val link = state.linkAsk
  var shown by remember { mutableStateOf<String?>(null) }
  if (link != null) shown = link
  val uriHandler = LocalUriHandler.current
  val cancel = stringResource(MRdesktopMain.strings.sg_set_cancel)
  MainSheet(link != null, onDismiss = { state.linkAsk = null }, dismissLabel = cancel) {
    MainSheetHead(GoMenuIcons.OneTime, stringResource(MRdesktopMain.strings.sg_main_link_ask_title), shown ?: "")
    Text(stringResource(MRdesktopMain.strings.sg_main_link_ask_text), style = sentinelTextStyle(13f, SimpleGo.Secondary, lineHeight = 18f / 13f))
    MainSheetButtons(cancel, stringResource(MRdesktopMain.strings.sg_set_open), true, danger = false, { state.linkAsk = null }) {
      val uri = state.linkAsk
      state.linkAsk = null
      if (uri != null) try {
        uriHandler.openUri(uri)
      } catch (e: Exception) {
        // no browser: nothing to open
      }
    }
  }
}
