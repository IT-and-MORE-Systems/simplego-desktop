package chat.simplex.app.notifications

import android.app.Application
import android.app.Notification
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import androidx.core.app.NotificationCompat
import androidx.test.core.app.ApplicationProvider
import chat.simplex.app.R
import chat.simplex.app.SimplexService
import chat.simplex.app.model.NtfManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Locale

/**
 * Every notification shows only the calculator's launcher label, in the language of the phone,
 * and the calculator icon; the lock screen version is the same (Briefing B12).
 * A plain Application: the app's own one starts the chat core.
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
class CalculatorNotificationTest {
  private val context: Context get() = ApplicationProvider.getApplicationContext()

  /** The messenger in another app language than the phone, as after the setup in English. */
  private fun withAppLanguage(language: String): Context {
    val conf = Configuration(context.resources.configuration).apply { setLocale(Locale.forLanguageTag(language)) }
    return context.createConfigurationContext(conf)
  }

  private val tap: PendingIntent
    get() = PendingIntent.getActivity(context, 0, Intent(), PendingIntent.FLAG_IMMUTABLE)

  private fun all(ctx: Context): Map<String, Notification> = mapOf(
    "service" to CalculatorNotification.service(ctx),
    "message" to CalculatorNotification.message(ctx, tap).setVibrate(longArrayOf(0, 250, 250, 250)).setSilent(false).build(),
    "summary" to CalculatorNotification.messageSummary(ctx, tap),
    "database" to CalculatorNotification.databaseProblem(ctx, tap)
  )

  private fun assertOnlyCalculator(name: String, n: Notification, title: String) {
    val extras = n.extras
    assertEquals(name, title, extras.getCharSequence(Notification.EXTRA_TITLE)?.toString())
    for (key in listOf(
      Notification.EXTRA_TEXT, Notification.EXTRA_SUB_TEXT, Notification.EXTRA_INFO_TEXT,
      Notification.EXTRA_BIG_TEXT, Notification.EXTRA_SUMMARY_TEXT, Notification.EXTRA_TITLE_BIG,
      Notification.EXTRA_TEXT_LINES, Notification.EXTRA_MESSAGES, Notification.EXTRA_CONVERSATION_TITLE,
      Notification.EXTRA_TEMPLATE, Notification.EXTRA_PEOPLE_LIST, Notification.EXTRA_PICTURE,
      Notification.EXTRA_LARGE_ICON, Notification.EXTRA_LARGE_ICON_BIG
    )) {
      assertNull("$name: $key", extras.get(key))
    }
    assertNull("$name: large icon", n.getLargeIcon())
    assertNull("$name: actions", n.actions)
    assertEquals("$name: count", 0, n.number)
    assertNull("$name: ticker", n.tickerText)
    assertEquals("$name: icon", R.drawable.calc_notification_icon, n.smallIcon.resId)
    assertEquals("$name: visibility", NotificationCompat.VISIBILITY_PUBLIC, n.visibility)
  }

  @Test
  @Config(qualifiers = "de")
  fun titleIsTheLabelInTheLanguageOfThePhone() {
    for ((name, n) in all(withAppLanguage("en"))) assertOnlyCalculator(name, n, "Rechner")
  }

  @Test
  @Config(qualifiers = "en")
  fun neverInTheAppLanguage() {
    for ((name, n) in all(withAppLanguage("de"))) assertOnlyCalculator(name, n, "Calculator")
  }

  @Test
  @Config(qualifiers = "de")
  fun lockScreenVersionIsTheSame() {
    for ((name, n) in all(context)) {
      val public = n.publicVersion
      assertNotNull("$name: public version", public)
      assertOnlyCalculator("$name public", public, "Rechner")
    }
  }

  @Test
  @Config(qualifiers = "de")
  fun messagesKeepTheirChannelAndGroup() {
    val message = CalculatorNotification.message(context, tap).build()
    assertEquals(NtfManager.MessageChannel, message.channelId)
    assertEquals(NtfManager.MessageGroup, message.group)
    assertEquals(SimplexService.NOTIFICATION_CHANNEL_ID, CalculatorNotification.service(context).channelId)
  }

  @Test
  @Config(qualifiers = "de")
  fun channelNamesInTheLanguageOfThePhone() {
    val app = withAppLanguage("en")
    assertEquals("Hintergrund", CalculatorNotification.serviceChannel(app).name)
    assertEquals("Mitteilungen", CalculatorNotification.messageChannel(app).name)
    assertEquals(android.app.NotificationManager.IMPORTANCE_LOW, CalculatorNotification.serviceChannel(app).importance)
  }

  @Test
  @Config(qualifiers = "de")
  fun probeOfTheSecurityCentrePasses() {
    assertTrue(CalculatorNotification.probe(context))
    assertTrue(CalculatorNotification.probe(withAppLanguage("en")))
  }

  @Test
  @Config(qualifiers = "de")
  fun probeFindsContent() {
    val title = CalculatorNotification.title(context)
    val withText = CalculatorNotification.message(context, tap).setContentText("Hallo").build()
    assertFalse(CalculatorNotification.showsOnlyCalculator(withText, title))
    val withSender = CalculatorNotification.message(context, tap).setContentTitle("Anna").build()
    assertFalse(CalculatorNotification.showsOnlyCalculator(withSender, title))
    val withCount = CalculatorNotification.message(context, tap).setNumber(3).build()
    assertFalse(CalculatorNotification.showsOnlyCalculator(withCount, title))
    val withAction = CalculatorNotification.message(context, tap).addAction(0, "OK", tap).build()
    assertFalse(CalculatorNotification.showsOnlyCalculator(withAction, title))
    val noPublic = NotificationCompat.Builder(context, NtfManager.MessageChannel).setContentTitle(title)
      .setSmallIcon(R.drawable.calc_notification_icon).setVisibility(NotificationCompat.VISIBILITY_PUBLIC).build()
    assertFalse(CalculatorNotification.showsOnlyCalculator(noPublic, title))
    val publicWithText = CalculatorNotification.message(context, tap)
      .setPublicVersion(NotificationCompat.Builder(context, NtfManager.MessageChannel).setContentTitle(title).setContentText("Hallo").build()).build()
    assertFalse(CalculatorNotification.showsOnlyCalculator(publicWithText, title))
    assertTrue(CalculatorNotification.showsOnlyCalculator(CalculatorNotification.message(context, tap).build(), title))
  }
}
