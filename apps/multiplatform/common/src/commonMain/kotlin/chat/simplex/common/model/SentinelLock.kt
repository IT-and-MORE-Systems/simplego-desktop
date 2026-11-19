package chat.simplex.common.model

/**
 * SENTINEL X: locks the messenger at once, from the double tap on Start. The Android app sets
 * it to the same lock as leaving the app: every messenger activity is finished and the
 * calculator, the root of the task, is shown. The desktop keeps the default, which does
 * nothing. Called on the main thread.
 */
object SentinelLock {
  @Volatile
  var lockNow: () -> Unit = {}
}
