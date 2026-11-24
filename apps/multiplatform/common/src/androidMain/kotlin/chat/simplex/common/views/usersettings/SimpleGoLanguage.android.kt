package chat.simplex.common.views.usersettings

import android.app.Activity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import chat.simplex.common.helpers.saveAppLocale
import chat.simplex.common.model.ChatController.appPrefs

/** The same as the language selector of the appearance settings: stores appLanguage and recreates the activity. */
@Composable
actual fun rememberSimpleGoLanguageSetter(): (String) -> Unit {
  val context = LocalContext.current
  return remember(context) {
    { code -> (context as? Activity)?.saveAppLocale(appPrefs.appLanguage, code) }
  }
}
