package chat.simplex.app.unlock

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.net.Uri
import android.os.Binder
import android.os.Bundle

/**
 * Delivery command, answered only for the adb shell (and root):
 *
 *   adb shell content call --uri content://<application id>.activation --method activate --arg <code>
 *   adb shell content call --uri content://<application id>.activation --method status
 *
 * `activate` stores the record of the activation code while the setup is not done, `status`
 * returns `activation=yes|no` and `setup=done|open`. Every other caller gets a
 * SecurityException; there is no query, insert, update or delete.
 */
class ActivationProvider : ContentProvider() {
  override fun onCreate(): Boolean = true

  override fun call(method: String, arg: String?, extras: Bundle?): Bundle {
    if (!ActivationCommands.isShellCaller(Binder.getCallingUid())) throw SecurityException("not allowed")
    val context = context ?: throw IllegalStateException("no context")
    val commands = ActivationCommands(Activation.store(context)) { Activation.setupDone(context) }
    val result = Bundle()
    when (method) {
      ActivationCommands.METHOD_ACTIVATE -> result.putString(ActivationCommands.RESULT, commands.activate(arg))
      ActivationCommands.METHOD_STATUS -> commands.status().forEach { (k, v) -> result.putString(k, v) }
      else -> result.putString(ActivationCommands.RESULT, ActivationCommands.ERROR_METHOD)
    }
    return result
  }

  override fun query(uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?, sortOrder: String?): Cursor? =
    throw UnsupportedOperationException()

  override fun getType(uri: Uri): String? = null

  override fun insert(uri: Uri, values: ContentValues?): Uri? = throw UnsupportedOperationException()

  override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = throw UnsupportedOperationException()

  override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int =
    throw UnsupportedOperationException()
}
