package app.glasstavern

import org.junit.Assert.*
import org.junit.Test

/** Тесты импорта чата SillyTavern (без Android). */
class ChatImportTest {
    private val jsonl = """
        {"user_name":"Аня","character_name":"Лис","create_date":"2024-06-05@15h12m30s","chat_metadata":{}}
        {"name":"Лис","is_user":false,"is_system":false,"send_date":"2024-06-05@15h12m31s123ms","mes":"Привет!","swipes":["Привет!","Здравствуй."],"swipe_id":1}
        {"name":"Аня","is_user":true,"is_system":false,"send_date":1717600000000,"mes":"Привет, Лис"}
        {"name":"Системное","is_user":false,"is_system":true,"send_date":"June 5, 2024 3:12pm","mes":"скрытое"}
        не json
        {"name":"Лис","is_user":false,"send_date":"June 5, 2024 3:15pm","mes":"Правленый текст","swipes":["Старый","Другой"],"swipe_id":0}
    """.trimIndent()

    @Test fun parsesHeaderMessagesSwipesAndSkipsSystem() {
        val p = STChat.parse(jsonl.toByteArray())!!
        assertEquals("Аня", p.userName); assertEquals("Лис", p.charName)
        assertEquals(3, p.messages.size)
        val a = p.messages[0]
        assertEquals("assistant", a.role); assertEquals(1, a.swipe); assertEquals(listOf("Привет!", "Здравствуй."), a.swipes)
        assertEquals("user", p.messages[1].role); assertEquals(1717600000000L, p.messages[1].time)
        // текст правленного после генерации сообщения главнее свайпа
        assertEquals("Правленый текст", p.messages[2].text)
        assertTrue(p.created > 0)
    }

    @Test fun acceptsMessagesWithoutHeaderAndJsonArray() {
        val noHeader = """{"name":"Бот","is_user":false,"mes":"раз"}
{"name":"Я","is_user":true,"mes":"два"}"""
        val p = STChat.parse(noHeader.toByteArray())!!
        assertEquals("Бот", p.charName); assertEquals("Я", p.userName); assertEquals(2, p.messages.size)
        assertTrue(p.messages[1].time > p.messages[0].time - 1)
        val arr = STChat.parse("""[{"name":"Бот","is_user":false,"mes":"x"}]""".toByteArray())!!
        assertEquals(1, arr.messages.size)
    }

    @Test fun rejectsGarbage() {
        assertNull(STChat.parse("".toByteArray()))
        assertNull(STChat.parse("просто текст".toByteArray()))
        assertNull(STChat.parse("""{"user_name":"a","character_name":"b"}""".toByteArray()))
    }

    @Test fun importedMessagesGetNumbered() {
        val p = STChat.parse(jsonl.toByteArray())!!
        val c = Numbering.normalize(Chat(characterId = "c", messages = p.messages))
        assertEquals(listOf(1, 2, 3), c.messages.map { it.num }); assertEquals(4, c.nextNum)
    }
}
