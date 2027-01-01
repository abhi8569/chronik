package app.chronik.chronik_app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DaybookMergeTest {
    private fun recap(key: String, createdAt: Long, markdown: String = "recap-$key") =
        DaybookRecap(key = key, markdown = markdown, model = "m", provider = "p", createdAt = createdAt)

    @Test
    fun restore_keeps_newer_local_recap_and_adds_missing_remote_recap() {
        val local = mapOf(
            "2026-12-29" to recap("2026-12-29", 200, "local newer"),
            "2026-12-28" to recap("2026-12-28", 100, "local older")
        )
        val incoming = DaybookBackup(
            format = DaybookRepository.BACKUP_FORMAT,
            dayRecaps = mapOf(
                "2026-12-29" to recap("2026-12-29", 150, "remote older"),
                "2026-12-28" to recap("2026-12-28", 300, "remote newer"),
                "2026-12-27" to recap("2026-12-27", 50, "remote new day")
            ),
            weekRecaps = mapOf(
                "2026-12-21" to recap("2026-12-21", 400, "week")
            ),
            dayChats = mapOf(
                "2026-12-29" to listOf(ChatMessage(id = "c2", role = "assistant", text = "remote answer", createdAt = 20))
            ),
            weekChats = mapOf(
                "2026-12-21" to listOf(ChatMessage(id = "w1", role = "user", text = "week q", createdAt = 10))
            )
        )

        val merged = mergeDaybookBackup(
            localDayRecaps = local,
            localWeekRecaps = emptyMap(),
            localDayChats = mapOf(
                "2026-12-29" to listOf(ChatMessage(id = "c1", role = "user", text = "local question", createdAt = 10))
            ),
            localWeekChats = emptyMap(),
            incoming = incoming
        )

        assertEquals("local newer", merged.dayRecaps["2026-12-29"]?.markdown)
        assertEquals("remote newer", merged.dayRecaps["2026-12-28"]?.markdown)
        assertEquals("remote new day", merged.dayRecaps["2026-12-27"]?.markdown)
        assertEquals(2, merged.result.dayRecaps)
        assertEquals(1, merged.result.weekRecaps)
        assertEquals(1, merged.result.dayChats)
        assertEquals(1, merged.result.weekChats)

        val chat = merged.dayChats["2026-12-29"].orEmpty()
        assertEquals(listOf("c1", "c2"), chat.map { it.id })
        assertEquals("local question", chat.first().text)
        assertEquals("remote answer", chat.last().text)
    }

    @Test
    fun restore_is_idempotent_and_deduplicates_chat_messages() {
        val existingChat = listOf(
            ChatMessage(id = "a", role = "user", text = "hello", createdAt = 1),
            ChatMessage(id = "b", role = "assistant", text = "hi", createdAt = 2)
        )
        val backup = DaybookBackup(
            format = DaybookRepository.BACKUP_FORMAT,
            dayRecaps = mapOf("2026-12-29" to recap("2026-12-29", 100)),
            dayChats = mapOf("2026-12-29" to existingChat)
        )
        val merged = mergeDaybookBackup(
            localDayRecaps = mapOf("2026-12-29" to recap("2026-12-29", 100)),
            localWeekRecaps = emptyMap(),
            localDayChats = mapOf("2026-12-29" to existingChat),
            localWeekChats = emptyMap(),
            incoming = backup
        )

        assertEquals(0, merged.result.total)
        assertEquals(existingChat, merged.dayChats["2026-12-29"])
        assertTrue(merged.weekRecaps.isEmpty())
    }
}
