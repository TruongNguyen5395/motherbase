package dev.hermeskotlin.core.chat

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ChatLinksTest {

    @Test
    fun aSessionLinkOpensThatChat() {
        val links = ChatLinks()
        links.follow(AppLink.Session("s1"))
        assertEquals(ChatLink(storedSessionId = "s1", title = null), links.pending.value)
    }

    @Test
    fun newChatLinksOpenANewChatWithOrWithoutDictation() {
        val links = ChatLinks()
        links.follow(AppLink.NewChat)
        val plain = assertNotNull(links.pending.value)
        assertNull(plain.storedSessionId)
        assertNull(assertNotNull(plain.draft).start)

        links.follow(AppLink.NewChatVoice)
        assertEquals(DraftStart.Dictation, links.pending.value?.draft?.start)
    }

    @Test
    fun aVoiceChatLinkOpensAFreshChatWithVoiceRatherThanDictation() {
        val links = ChatLinks()
        links.follow(AppLink.Session("s1"))
        links.follow(assertNotNull(AppLink.parse("hermes://voice-chat")))
        val chat = assertNotNull(links.pending.value)
        assertNull(chat.storedSessionId)
        assertNull(chat.bot)
        val draft = assertNotNull(chat.draft)
        assertEquals(DraftStart.VoiceChat, draft.start)
        assertEquals(DraftStart.VoiceChat, draft.withNotice("A notice.").start)
    }

    @Test
    fun aShareToABotOpensItsChatWithTheDraft() {
        val links = ChatLinks()
        val draft = ComposeDraft(text = "look at this")
        links.shareToBot("scribe", draft)
        val link = assertNotNull(links.pending.value)
        assertEquals("scribe", link.bot)
        // The bot's chat is looked up when it opens.
        assertNull(link.storedSessionId)
        assertEquals(draft, link.draft)
    }

    @Test
    fun aNoticeAddedToADraftComesFirstAndKeepsTheRest() {
        val files = listOf(OutgoingAttachment(id = "f", name = "a.txt", mimeType = "text/plain", bytes = ByteArray(1)))
        val draft = ComposeDraft(text = "look", attachments = files, notice = "Only the first 10 files were attached.")

        val moved = draft.withNotice("Couldn't open Scribe's chat.")

        assertEquals("Couldn't open Scribe's chat. Only the first 10 files were attached.", moved.notice)
        assertEquals("look", moved.text)
        assertEquals(files, moved.attachments)
        assertEquals("Couldn't open Scribe's chat.", ComposeDraft(text = "look").withNotice("Couldn't open Scribe's chat.").notice)
    }

    @Test
    fun onlyTheLatestLinkIsKeptAndConsumedOnce() {
        val links = ChatLinks()
        links.newChat(ComposeDraft(text = "first"))
        val first = assertNotNull(links.pending.value)
        links.newChat(ComposeDraft(text = "second"))
        links.consume(first)
        assertEquals("second", links.pending.value?.draft?.text)

        links.consume(assertNotNull(links.pending.value))
        assertNull(links.pending.value)
    }

    @Test
    fun openPreservesExplicitLaunchAndSecondaryProfiles() {
        val links = ChatLinks()
        links.open("s1", "Default", profile = null, hasProfile = true)
        val launch = assertNotNull(links.pending.value)
        assertNull(launch.profile)
        assertTrue(launch.hasProfile)

        links.open("s2", "Work", profile = "work")
        val secondary = assertNotNull(links.pending.value)
        assertEquals("work", secondary.profile)
        assertTrue(secondary.hasProfile)

        links.open("s3", "Legacy")
        val legacy = assertNotNull(links.pending.value)
        assertNull(legacy.profile)
        assertFalse(legacy.hasProfile)
    }
}
