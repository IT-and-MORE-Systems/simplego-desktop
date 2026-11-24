package chat.simplex.app

import chat.simplex.common.model.SentinelServerCheck
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Which message a tap on the stopped indicators shows (Briefing B12, Task 4). */
class SentinelServerCheckTest {
  @Test
  fun failedCheckShowsTheServerMessage() {
    assertTrue(SentinelServerCheck.showsMessage(chatStopped = true, checkFailed = true))
  }

  @Test
  fun everyOtherStopKeepsTheUpstreamText() {
    assertFalse(SentinelServerCheck.showsMessage(chatStopped = true, checkFailed = false))
  }

  @Test
  fun runningChatNeverShowsIt() {
    assertFalse(SentinelServerCheck.showsMessage(chatStopped = false, checkFailed = true))
    assertFalse(SentinelServerCheck.showsMessage(chatStopped = false, checkFailed = false))
  }

  @Test
  fun passedCheckClearsTheFailure() {
    SentinelServerCheck.failed.value = true
    SentinelServerCheck.checked(serversInUse = true)
    assertFalse(SentinelServerCheck.failed.value)
  }
}
