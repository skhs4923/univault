package com.example

import androidx.credentials.exceptions.GetCredentialProviderConfigurationException
import androidx.credentials.exceptions.NoCredentialException
import com.example.data.model.AiChatSession
import com.example.data.model.FlashcardItem
import com.example.data.repository.DiscussionRepository
import com.example.ui.viewmodel.AuthViewModel
import com.example.ui.viewmodel.ChatMessage
import com.example.ui.viewmodel.DiscussionViewModel
import com.example.ui.viewmodel.FlashcardViewModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WebParityFeaturesTest {

    @Test
    fun stripMarkdownAndLatex_cleansMarkdownHeadingsBoldCodeAndLatex() {
        val raw = """
            ### **Newton's Second Law**
            - Formula: ${"$$"}F = m \cdot a${"$$"} and inline ${"$"}E = mc^2${"$"}
            - Use `println(x)` and check [Physics Notes](https://example.com)
            ```kotlin
            val force = mass * acc
            ```
        """.trimIndent()

        val cleaned = AiChatSession.stripMarkdownAndLatex(raw)

        assertFalse("Should not contain bold markers", cleaned.contains("**"))
        assertFalse("Should not contain headings", cleaned.contains("#"))
        assertFalse("Should not contain backticks", cleaned.contains("`"))
        assertFalse("Should not contain dollar signs", cleaned.contains("$"))
        assertTrue("Should keep core text", cleaned.contains("Newton's Second Law"))
        assertTrue("Should keep link label", cleaned.contains("Physics Notes"))
        assertTrue("Should keep equation content", cleaned.contains("E = mc^2"))
    }

    @Test
    fun derivePreview_stripsRawSyntaxFromSavedSnippet() {
        val messages = listOf(
            ChatMessage(id = "1", sender = "user", text = "Explain **big-O**"),
            ChatMessage(id = "2", sender = "ai", text = "## Complexity\nTime is \$O(n \\log n)\$ with `mergeSort()`.")
        )
        val preview = AiChatSession.derivePreview(messages)
        assertTrue(preview.startsWith("AI: "))
        assertFalse(preview.contains("##"))
        assertFalse(preview.contains("`"))
        assertFalse(preview.contains("$"))
        assertTrue(preview.contains("Complexity"))
        assertTrue(preview.contains("mergeSort()"))
    }

    @Test
    fun sanitizeCardsForDeck_filtersBlankAndPreservesFields() {
        val input = listOf(
            FlashcardItem(id = "c1", front = "  What is ACID? ", back = " Atomicity, Consistency, Isolation, Durability ", hint = " DB ", topic = ""),
            FlashcardItem(id = "c2", front = "Incomplete", back = "   "),
            FlashcardItem(id = "", front = "BFS", back = "Breadth-First Search", topic = "Graphs", isMastered = true, reviewCount = 3)
        )
        val sanitized = FlashcardViewModel.sanitizeCardsForDeck(input, defaultTopic = "DBMS")

        assertEquals(2, sanitized.size)
        assertEquals("c1", sanitized[0].id)
        assertEquals("What is ACID?", sanitized[0].front)
        assertEquals("Atomicity, Consistency, Isolation, Durability", sanitized[0].back)
        assertEquals("DB", sanitized[0].hint)
        assertEquals("DBMS", sanitized[0].topic)
        assertTrue(sanitized[1].id.isNotBlank())
        assertEquals("Graphs", sanitized[1].topic)
        assertTrue(sanitized[1].isMastered)
        assertEquals(3, sanitized[1].reviewCount)
    }

    @Test
    fun discussionChannels_protectsDefaultsAndNormalizesCustomNames() {
        assertTrue(DiscussionViewModel.isProtectedChannel("General"))
        assertTrue(DiscussionViewModel.isProtectedChannel("general"))
        assertTrue(DiscussionViewModel.isProtectedChannel("#exam-prep"))
        assertTrue(DiscussionViewModel.isProtectedChannel("notes-exchange"))
        assertFalse(DiscussionViewModel.isProtectedChannel("cs-301"))
        assertFalse(DiscussionViewModel.isProtectedChannel("study-group"))

        assertTrue(DiscussionRepository.isProtectedChannelName("General"))
        assertTrue(DiscussionRepository.isProtectedChannelName("#exam-prep"))
        assertTrue(DiscussionRepository.isProtectedChannelName("notes-exchange"))
        assertFalse(DiscussionRepository.isProtectedChannelName("cs-301"))

        assertEquals("cs-301-lab", DiscussionViewModel.normalizeChannelName("  #cs 301 lab!!  "))
        assertEquals("", DiscussionViewModel.normalizeChannelName("   ###   "))

        val visible = DiscussionViewModel.buildVisibleChannels(
            customChannels = listOf("cs-301", "General"),
            hiddenChannelKeys = setOf("old-room"),
            discoveredChannels = listOf("old-room", "ml-club", "exam-prep")
        )
        assertEquals(listOf("General", "exam-prep", "notes-exchange", "cs-301", "ml-club"), visible)
    }

    @Test
    fun discussionChannels_renameAndDeleteRestrictedToCollegeOwnerOnly() {
        val ownerUid = "owner_alice"
        val memberUid = "member_bob"

        // Owner capability check
        assertTrue(DiscussionViewModel.canManageCustomChannels(ownerUid, ownerUid))
        assertFalse(DiscussionViewModel.canManageCustomChannels(memberUid, ownerUid))
        assertFalse(DiscussionViewModel.canManageCustomChannels("", ownerUid))
        assertFalse(DiscussionViewModel.canManageCustomChannels(ownerUid, ""))
        assertFalse(DiscussionViewModel.canManageCustomChannels("   ", "   "))

        // College owner can rename/delete custom channels, but never protected defaults
        assertTrue(DiscussionViewModel.canRenameOrDeleteChannel("cs-301", ownerUid, ownerUid))
        assertTrue(DiscussionViewModel.canRenameOrDeleteChannel("ml-club", ownerUid, ownerUid))
        assertFalse(DiscussionViewModel.canRenameOrDeleteChannel("General", ownerUid, ownerUid))
        assertFalse(DiscussionViewModel.canRenameOrDeleteChannel("#general", ownerUid, ownerUid))
        assertFalse(DiscussionViewModel.canRenameOrDeleteChannel("exam-prep", ownerUid, ownerUid))
        assertFalse(DiscussionViewModel.canRenameOrDeleteChannel("notes-exchange", ownerUid, ownerUid))

        // Non-owner college member can NEVER rename or delete any channel (custom or default)
        assertFalse(DiscussionViewModel.canRenameOrDeleteChannel("cs-301", memberUid, ownerUid))
        assertFalse(DiscussionViewModel.canRenameOrDeleteChannel("ml-club", memberUid, ownerUid))
        assertFalse(DiscussionViewModel.canRenameOrDeleteChannel("General", memberUid, ownerUid))
        assertFalse(DiscussionViewModel.canRenameOrDeleteChannel("exam-prep", memberUid, ownerUid))
        assertFalse(DiscussionViewModel.canRenameOrDeleteChannel("notes-exchange", memberUid, ownerUid))
    }

    @Test
    fun authSignInErrorFormatter_surfacesReadableMessagesForExceptions() {
        val noCredMsg = AuthViewModel.formatSignInError(NoCredentialException("no accounts"))
        assertTrue(noCredMsg.contains("Google account", ignoreCase = true))

        val providerMsg = AuthViewModel.formatSignInError(GetCredentialProviderConfigurationException("missing provider"))
        assertTrue(providerMsg.contains("Google Play Services", ignoreCase = true))

        val authMsg = AuthViewModel.formatFirebaseAuthError("ERROR_INVALID_CREDENTIAL", "invalid token")
        assertTrue(authMsg.contains("SHA-1", ignoreCase = true))
        assertTrue(authMsg.contains("ERROR_INVALID_CREDENTIAL"))

        val networkAuthMsg = AuthViewModel.formatFirebaseAuthError("ERROR_NETWORK_REQUEST_FAILED", "")
        assertTrue(networkAuthMsg.contains("Network error", ignoreCase = true))

        val genericMsg = AuthViewModel.formatSignInError(IllegalStateException("Custom failure detail"))
        assertTrue(genericMsg.contains("Custom failure detail"))

        val blankMsg = AuthViewModel.formatSignInError(RuntimeException(""))
        assertTrue(blankMsg.contains("RuntimeException"))
    }
}
