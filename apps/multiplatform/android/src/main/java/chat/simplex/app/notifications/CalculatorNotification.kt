package chat.simplex.app.notifications

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.content.res.Resources
import androidx.core.app.NotificationCompat
import chat.simplex.app.MainActivity
import chat.simplex.app.R
import chat.simplex.app.SimplexService
import chat.simplex.app.model.NtfManager

/**
 * Every notification of the app shows only the calculator (decision of 2026-11-18): the
 * calculator's launcher label as the title, in the language of the phone like the calculator
 * itself (SystemLocale in the calculator module), never in the app language of the messenger,
 * and a monochrome calculator icon. No text, no sender, no picture, no count, no style, no group
 * text and no action; the lock screen shows the same. Tapping opens the app, which starts with
 * the calculator, locked.
 */
object CalculatorNotification {
  /** The app resources in the languages of the phone. */
  fun systemResources(context: Context): Resources {
    val conf = Configuration(context.resources.configuration).apply { setLocales(Resources.getSystem().configuration.locales) }
    return context.createConfigurationContext(conf).resources
  }

  /** The launcher label of the calculator, as the launcher shows it. */
  fun title(context: Context): String = systemResources(context).getString(R.string.calculator_label)

  /**
   * Title and icon, and the same as the public version for the lock screen. Callers add only
   * behaviour (priority, sound, grouping, auto cancel), never content.
   */
  fun builder(context: Context, channelId: String, contentIntent: PendingIntent?): NotificationCompat.Builder {
    val title = title(context)
    val public = shown(context, channelId, title, contentIntent).build()
    return shown(context, channelId, title, contentIntent).setPublicVersion(public)
  }

  private fun shown(context: Context, channelId: String, title: String, contentIntent: PendingIntent?): NotificationCompat.Builder =
    NotificationCompat.Builder(context, channelId)
      .setContentTitle(title)
      .setSmallIcon(R.drawable.calc_notification_icon)
      .setContentIntent(contentIntent)
      .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)

  /** Opens the app, which starts with the calculator, locked. */
  fun openApp(context: Context): PendingIntent =
    PendingIntent.getActivity(context, 0, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)

  /** The ongoing notification of the background service: title and icon, silent, without time. */
  fun service(context: Context): Notification =
    builder(context, SimplexService.NOTIFICATION_CHANNEL_ID, openApp(context))
      .setSilent(true)
      .setShowWhen(false)
      .setOngoing(true) // Starting SDK 33 / Android 13, foreground notifications can be swiped away
      .build()

  /**
   * New message, contact connected, contact request, deleted message, error: title and icon on
   * the message channel, with the priority and grouping of upstream. Sound and vibration are
   * set by the caller as upstream did.
   */
  fun message(context: Context, contentIntent: PendingIntent): NotificationCompat.Builder =
    builder(context, NtfManager.MessageChannel, contentIntent)
      .setPriority(NotificationCompat.PRIORITY_HIGH)
      .setGroup(NtfManager.MessageGroup)
      .setGroupAlertBehavior(NotificationCompat.GROUP_ALERT_CHILDREN)
      .setAutoCancel(true)

  /** The summary of the message group: the same title and icon, no text and no count. */
  fun messageSummary(context: Context, contentIntent: PendingIntent): Notification =
    builder(context, NtfManager.MessageChannel, contentIntent)
      .setGroup(NtfManager.MessageGroup)
      .setGroupAlertBehavior(NotificationCompat.GROUP_ALERT_CHILDREN)
      .setGroupSummary(true)
      .build()

  /** A database problem found by the background service: title and icon, silent, without time. */
  fun databaseProblem(context: Context, contentIntent: PendingIntent): Notification =
    builder(context, SimplexService.NOTIFICATION_CHANNEL_ID, contentIntent)
      .setSilent(true)
      .setShowWhen(false)
      .build()

  /**
   * "Hintergrund" / "Background": the lowest importance Android allows for the notification of
   * a foreground service, so silent, without vibration and without a badge. Android keeps the
   * importance of an existing channel; it has been low since upstream.
   */
  fun serviceChannel(context: Context): NotificationChannel =
    NotificationChannel(SimplexService.NOTIFICATION_CHANNEL_ID, systemResources(context).getString(R.string.ntf_channel_background), NotificationManager.IMPORTANCE_LOW).apply {
      setShowBadge(false)
      enableVibration(false)
    }

  /** "Mitteilungen" / "Notifications": new messages, with the sound and vibration of upstream. */
  fun messageChannel(context: Context): NotificationChannel =
    NotificationChannel(NtfManager.MessageChannel, systemResources(context).getString(R.string.ntf_channel_notifications), NotificationManager.IMPORTANCE_HIGH)

  /**
   * When the language of the phone changes: the existing channels get their new names and a
   * shown service notification its new title. Channels that do not exist yet are not created
   * here; the app creates them once notifications are allowed.
   */
  class LocaleChangedReceiver: BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
      if (intent.action != Intent.ACTION_LOCALE_CHANGED) return
      val manager = context.getSystemService(NotificationManager::class.java) ?: return
      if (manager.getNotificationChannel(SimplexService.NOTIFICATION_CHANNEL_ID) != null) manager.createNotificationChannel(serviceChannel(context))
      if (manager.getNotificationChannel(NtfManager.MessageChannel) != null) manager.createNotificationChannel(messageChannel(context))
      if (manager.activeNotifications.any { it.id == SimplexService.SIMPLEX_SERVICE_ID }) {
        manager.notify(SimplexService.SIMPLEX_SERVICE_ID, service(context))
      }
    }
  }
}
