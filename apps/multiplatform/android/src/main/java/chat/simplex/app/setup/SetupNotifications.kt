package chat.simplex.app.setup

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import chat.simplex.app.R

/**
 * The only place that asks for the notification permission: the setup page after the confirmed
 * code (Mitteilungen.dc.html). The messenger itself never asks (SetNotificationsModeAdditions);
 * later the user turns notifications on in the Android settings of the app.
 */
object SetupNotifications {
  /** Android 13 and later, and the permission not granted yet. */
  fun shouldAsk(context: Context): Boolean =
    Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
}

/**
 * Mitteilungen.dc.html, without its back button: the page follows the commit point, like the
 * finish page. The primary button asks Android for the permission; whatever the answer, and
 * with the pill without asking, the setup continues with [done].
 */
@Composable
fun NotificationsPage(done: () -> Unit) {
  val request = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { done() }
  SetupScreen(
    primary = setupString(R.string.setup_notifications_allow),
    onPrimary = {
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) request.launch(Manifest.permission.POST_NOTIFICATIONS) else done()
    },
    gap = 32.dp
  ) {
    CircleTile(SetupIcons.Bell, 112.dp, 52.dp)
    TitleBlock(setupString(R.string.setup_notifications_title), setupString(R.string.setup_notifications_text), 30, 10.dp)
    SecondaryPill(setupString(R.string.setup_notifications_later), done)
  }
}
