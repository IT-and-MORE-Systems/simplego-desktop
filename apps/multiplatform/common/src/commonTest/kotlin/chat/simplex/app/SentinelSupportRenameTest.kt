package chat.simplex.app

import chat.simplex.common.model.*
import chat.simplex.common.model.SentinelSupport.OldNameTarget
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** The one-time rename of the support contact of existing installs (Briefing B13c, 3). Made-up ids. */
class SentinelSupportRenameTest {
  private val supportConnId = 7L

  private fun connection(connId: Long, alias: String): ChatInfo =
    ChatInfo.ContactConnection(
      PendingContactConnection(
        pccConnId = connId,
        pccAgentConnId = "abcd",
        pccConnStatus = ConnStatus.New,
        viaContactUri = true,
        localAlias = alias,
        createdAt = kotlinx.datetime.Clock.System.now(),
        updatedAt = kotlinx.datetime.Clock.System.now()
      )
    )

  private fun contact(contactId: Long, connId: Long?, alias: String): ChatInfo {
    val c = Contact.sampleData
    return ChatInfo.Direct(
      c.copy(
        contactId = contactId,
        activeConn = connId?.let { Connection.sampleData.copy(connId = it) },
        profile = c.profile.copy(localAlias = alias)
      )
    )
  }

  @Test
  fun pendingSupportConnectionWithTheOldNameIsRenamed() {
    val chats = listOf(connection(3, ""), connection(supportConnId, SentinelSupport.OLD_LOCAL_NAME))
    assertEquals(OldNameTarget.Connection(supportConnId), SentinelSupport.oldNameTarget(chats, supportConnId))
  }

  @Test
  fun acceptedSupportContactWithTheOldNameIsRenamed() {
    val chats = listOf(contact(5, 4, ""), contact(9, supportConnId, SentinelSupport.OLD_LOCAL_NAME))
    assertEquals(OldNameTarget.Contact(9), SentinelSupport.oldNameTarget(chats, supportConnId))
  }

  @Test
  fun theNewNameIsNotRenamedAgain() {
    val chats = listOf(connection(supportConnId, SentinelSupport.LOCAL_NAME), contact(9, supportConnId, SentinelSupport.LOCAL_NAME))
    assertNull(SentinelSupport.oldNameTarget(chats, supportConnId))
  }

  @Test
  fun anotherChatWithTheOldNameIsNeverRenamed() {
    val chats = listOf(connection(3, SentinelSupport.OLD_LOCAL_NAME), contact(5, 4, SentinelSupport.OLD_LOCAL_NAME))
    assertNull(SentinelSupport.oldNameTarget(chats, supportConnId))
  }

  @Test
  fun withoutTheStoredConnectionIdNothingIsRenamed() {
    val chats = listOf(connection(supportConnId, SentinelSupport.OLD_LOCAL_NAME), contact(9, supportConnId, SentinelSupport.OLD_LOCAL_NAME))
    assertNull(SentinelSupport.oldNameTarget(chats, null))
  }

  @Test
  fun onlyTheExactOldNameIsRenamed() {
    val chats = listOf(
      connection(supportConnId, "SENTINEL X Support "),
      contact(9, supportConnId, "sentinel x support"),
      contact(10, null, SentinelSupport.OLD_LOCAL_NAME)
    )
    assertNull(SentinelSupport.oldNameTarget(chats, supportConnId))
  }
}
