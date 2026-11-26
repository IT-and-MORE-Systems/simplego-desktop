package chat.simplex.common.simplego.desktop.main

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import chat.simplex.common.ui.theme.*
import chat.simplex.common.views.chatlist.sentinelInitials
import chat.simplex.common.views.helpers.ProfileImage
import chat.simplex.res.*
import dev.icerock.moko.resources.compose.stringResource

/**
 * The dashboard across the pane on top of every settings category (settings-desktop-v3.dc.html,
 * Briefing Desktop 15, section 5.2): the symbol, the avatar or the mark, a key statement and two or
 * three figures in small tiles; Connection shows the route instead. One sheen pass when it opens.
 */
@Composable
internal fun SettingsHeroView(c: SettingsCategory, hero: SettingsHero, facts: SettingsFacts) {
  val label = stringResource(SettingsRows.label(c))
  Box(Modifier.fillMaxWidth().dashboardSurface().dashboardSheen().semantics { contentDescription = label }) {
    when (hero) {
      is SettingsHero.Route -> Row(
        Modifier.fillMaxWidth().padding(horizontal = 28.dp, vertical = 26.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(28.dp)
      ) {
        HeroRoute(hero.viaTor, Modifier.weight(1f))
        HeroStats(hero.stats, fixed = true)
      }
      is SettingsHero.Plain -> Row(
        Modifier.fillMaxWidth().padding(horizontal = 28.dp, vertical = 24.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(20.dp)
      ) {
        when (hero.mark) {
          HeroMark.AVATAR -> HeroAvatar(facts.name, facts.image)
          HeroMark.LOGO -> SimpleGoMark(76.dp)
          HeroMark.ICON -> Leuchtring(SettingsIcons.of(c), 76.dp, iconSize = 34.dp)
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
          Text(settingsText(hero.title), style = sentinelTextStyle(28f, SimpleGo.Text, FontWeight.SemiBold, SpaceGrotesk, lineHeight = 34f / 28f), maxLines = 2, overflow = TextOverflow.Ellipsis)
          hero.sub?.let { Text(settingsText(it), style = sentinelTextStyle(14f, SimpleGo.Secondary, lineHeight = 20f / 14f), maxLines = 2, overflow = TextOverflow.Ellipsis) }
        }
        HeroStats(hero.stats, fixed = false)
      }
    }
  }
}

@Composable
private fun HeroStats(stats: List<HeroStat>, fixed: Boolean) {
  if (stats.isEmpty()) return
  Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
    for (s in stats) {
      Column(
        Modifier.then(if (fixed) Modifier.width(112.dp) else Modifier.widthIn(min = 112.dp)).height(88.dp).dashTile().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically)
      ) {
        Text(settingsText(s.value), style = sentinelTextStyle(22f, if (s.gold) SimpleGo.Gold else SimpleGo.Text, FontWeight.SemiBold, SpaceGrotesk, lineHeight = 28f / 22f), maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(settingsText(s.label), style = sentinelTextStyle(12f, SimpleGo.Secondary), maxLines = 1, overflow = TextOverflow.Ellipsis)
      }
    }
  }
}

@Composable
private fun HeroAvatar(name: String, image: String?) {
  Box(Modifier.size(76.dp).simpleGoDisc().border(2.5.dp, SimpleGo.Gold, CircleShape), contentAlignment = Alignment.Center) {
    if (image != null) {
      ProfileImage(size = 71.dp, image = image)
    } else {
      Text(sentinelInitials(name).take(1).ifEmpty { "?" }, style = sentinelTextStyle(32f, SimpleGo.GoldLight, FontWeight.SemiBold, SpaceGrotesk))
    }
  }
}

/** The route: this laptop, Tor with three hops (or direct), your server; the line from gold over dark gold to gold. */
@Composable
private fun HeroRoute(viaTor: Boolean, modifier: Modifier) {
  Column(modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) {
    Box(Modifier.fillMaxWidth().height(60.dp)) {
      Canvas(Modifier.matchParentSize()) {
        val l = 30.dp.toPx()
        drawRect(
          Brush.horizontalGradient(listOf(SimpleGo.Gold, SettingsColors.RouteMid, SimpleGo.Gold), startX = l, endX = size.width - l),
          Offset(l, 29.dp.toPx()), Size(size.width - 2 * l, 2.dp.toPx())
        )
        if (viaTor) {
          for (x in listOf(0.33f, 0.5f, 0.67f)) {
            val c = Offset(size.width * x, 30.dp.toPx())
            drawCircle(SettingsColors.HopRing, 16.dp.toPx(), c)
            drawCircle(SimpleGo.Gold, 10.dp.toPx(), c)
          }
        }
      }
      Leuchtring(MainIcons.Laptop, 60.dp, iconSize = 26.dp, modifier = Modifier.align(Alignment.CenterStart))
      Leuchtring(MainIcons.Server, 60.dp, iconSize = 26.dp, modifier = Modifier.align(Alignment.CenterEnd))
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
      val style = sentinelTextStyle(13f, SimpleGo.Secondary, lineHeight = 18f / 13f)
      Text(stringResource(MRdesktopMain.strings.sg_set_this_laptop), style = style, maxLines = 1)
      Text(stringResource(if (viaTor) MRdesktopMain.strings.sg_set_tor_hops else MRdesktopMain.strings.sg_set_direct_hop), style = style, maxLines = 1)
      Text(stringResource(MRdesktopMain.strings.sg_set_your_server), style = style, maxLines = 1)
    }
  }
}
