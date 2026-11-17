package chat.simplex.common.views.usersettings

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.ActivityCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import chat.simplex.common.platform.Log
import chat.simplex.common.platform.TAG
import chat.simplex.common.platform.rememberLauncherForResult
import chat.simplex.common.ui.theme.DEFAULT_PADDING
import chat.simplex.common.ui.theme.SentinelGold
import chat.simplex.common.ui.theme.SentinelOnGold
import chat.simplex.res.*
import dev.icerock.moko.resources.compose.stringResource

private const val PREFS = "sentinelx"
private const val PREF_ASKED = "notificationsPermissionAsked"

// A result faster than this came without a system dialog: Android no longer asks
private const val NO_DIALOG_MS = 500L

/**
 * While the app may not show notifications: a short hint and the gold button "Allow
 * notifications". The button asks for the permission while Android still allows asking (never
 * asked here, or Android would show its rationale after a denial), otherwise it opens the
 * app's notification settings in Android. Both are launched for a result, so the messenger
 * does not lock while the user is there (ForResultLaunch, at most 60 s). The hint disappears
 * as soon as notifications are allowed.
 */
@Composable
actual fun NotificationsPermissionHint() {
  val context = LocalContext.current
  var allowed by remember { mutableStateOf(notificationsAllowed(context)) }
  val lifecycleOwner = LocalLifecycleOwner.current
  DisposableEffect(lifecycleOwner) {
    val observer = LifecycleEventObserver { _, event ->
      if (event == Lifecycle.Event.ON_RESUME) allowed = notificationsAllowed(context)
    }
    lifecycleOwner.lifecycle.addObserver(observer)
    onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
  }
  val settings = rememberLauncherForResult(ActivityResultContracts.StartActivityForResult()) {
    allowed = notificationsAllowed(context)
  }
  val requestedAt = remember { longArrayOf(0) }
  val request = rememberLauncherForResult(ActivityResultContracts.RequestPermission()) {
    allowed = notificationsAllowed(context)
    if (!allowed && SystemClock.elapsedRealtime() - requestedAt[0] < NO_DIALOG_MS) {
      openNotificationSettings(context) { settings.launch(it) }
    }
  }
  if (allowed) return

  Column(
    Modifier.fillMaxWidth().padding(horizontal = DEFAULT_PADDING, vertical = DEFAULT_PADDING),
    horizontalAlignment = Alignment.CenterHorizontally
  ) {
    Text(
      stringResource(MR.strings.sx_notifications_permission_hint),
      color = MaterialTheme.colors.secondary,
      fontSize = 14.sp,
      textAlign = TextAlign.Center
    )
    Spacer(Modifier.height(16.dp))
    Box(
      Modifier
        .fillMaxWidth()
        .height(56.dp)
        .clip(RoundedCornerShape(16.dp))
        .background(SentinelGold)
        .clickable(role = Role.Button) {
          if (canAsk(context)) {
            prefs(context).edit().putBoolean(PREF_ASKED, true).apply()
            requestedAt[0] = SystemClock.elapsedRealtime()
            request.launch(Manifest.permission.POST_NOTIFICATIONS)
          } else {
            openNotificationSettings(context) { settings.launch(it) }
          }
        },
      contentAlignment = Alignment.Center
    ) {
      Text(
        stringResource(MR.strings.sx_notifications_permission_allow),
        color = SentinelOnGold,
        fontSize = 17.sp,
        fontWeight = FontWeight.SemiBold
      )
    }
  }
}

private fun notificationsAllowed(context: Context): Boolean =
  NotificationManagerCompat.from(context).areNotificationsEnabled()

private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

/** Whether Android would still show its permission dialog. */
private fun canAsk(context: Context): Boolean {
  if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return false
  if (ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) {
    // Granted, but the notifications are turned off in the Android settings
    return false
  }
  val activity = context.activity() ?: return false
  return !prefs(context).getBoolean(PREF_ASKED, false) ||
      ActivityCompat.shouldShowRequestPermissionRationale(activity, Manifest.permission.POST_NOTIFICATIONS)
}

private fun openNotificationSettings(context: Context, launch: (Intent) -> Unit) {
  val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
    .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
  try {
    launch(intent)
  } catch (e: Exception) {
    Log.e(TAG, "NotificationsPermissionHint: cannot open the notification settings: ${e.javaClass.simpleName}")
  }
}

private tailrec fun Context.activity(): Activity? = when (this) {
  is Activity -> this
  is ContextWrapper -> baseContext.activity()
  else -> null
}
