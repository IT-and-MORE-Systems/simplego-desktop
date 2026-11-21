package chat.simplex.common.model

/**
 * SENTINEL X: called by [ChatController.startChat] right after the core started the chat with a
 * user, before any other command that can create or use a connection. The core accepts the
 * server commands only once the chat runs, so this is the earliest point. The desktop sets it to
 * apply its activation (servers and network mode); when it returns false, startChat stops the
 * chat again. Other platforms keep the default.
 */
object SentinelChatStart {
  @Volatile
  var serversInUse: suspend () -> Boolean = { true }
}
