package chat.simplex.common.model

/**
 * SENTINEL X: called by [ChatController.startChat] right after the core started the chat with a
 * user, before any other command that can create or use a connection. The core accepts the
 * server commands only once the chat runs, so this is the earliest point. The Android app sets
 * it to check (and if needed apply) its built-in servers; the desktop sets it to apply its
 * activation (servers and network mode). When it returns false, startChat stops the chat again.
 */
object SentinelChatStart {
  @Volatile
  var serversInUse: suspend () -> Boolean = { true }
}
