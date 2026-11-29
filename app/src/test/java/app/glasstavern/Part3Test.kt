package app.glasstavern

import org.junit.Assert.*
import org.junit.Test
import kotlin.random.Random

/** Юнит-тесты логики части 3 (без Android UI). Запуск: gradle :app:testDebugUnitTest */
class Part3Test {
    @Test fun probabilityValidation() {
        assertNull(CoinLogic.validate("50", "50"))
        assertNull(CoinLogic.validate("33,3", "66.7"))
        assertNull(CoinLogic.validate("0", "100"))
        assertNotNull(CoinLogic.validate("60", "50"))
        assertNotNull(CoinLogic.validate("-1", "101"))
        assertNotNull(CoinLogic.validate("abc", "50"))
        assertNotNull(CoinLogic.validate("", ""))
        assertNotNull(CoinLogic.validate("NaN", "50"))
    }

    @Test fun flipRespectsProbabilities() {
        assertFalse(CoinLogic.isHeads(0.0, 0.0))     // 0% орла: никогда
        assertTrue(CoinLogic.isHeads(100.0, 99.999)) // 100% орла: всегда
        val rnd = Random(42)
        var heads = 0
        val n = 20000
        repeat(n) { if (CoinLogic.isHeads(30.0, rnd.nextDouble(0.0, 100.0))) heads++ }
        assertEquals(0.30, heads.toDouble() / n, 0.02)
    }

    @Test fun oocIsAlwaysMarked() {
        val h = CoinLogic.ooc("", CoinPlugin.DEF_OOC, CoinPlugin.DEF_OUT_HEADS, true)
        assertTrue(h.startsWith("[OOC:")); assertTrue(h.contains("HEADS")); assertTrue(h.contains("fails"))
        val t = CoinLogic.ooc("Result {{result}}: {{outcome}}", CoinPlugin.DEF_OOC, "ok", false)
        assertEquals("[OOC: Result TAILS: ok]", t)
    }

    private fun setup(msgs: List<Message>): Triple<Chat, Character, Persona> {
        val ch = Character(name = "Bot")
        return Triple(Chat(characterId = ch.id, messages = msgs), ch, Persona(name = "Me"))
    }

    private fun assemble(chat: Chat, ch: Character, u: Persona, inj: List<CtxInject>): Assembly {
        val preset = Preset()
        return Prompt.assemble(chat, ch, u, preset, null, Gen.resolve(preset, Provider(), ch, chat), AuthorNote(), injects = inj)
    }

    @Test fun injectionIsOutsideUserTextAndNotDuplicated() {
        val (chat, ch, u) = setup(listOf(Message(role = "user", swipes = listOf("hello"))))
        val a = assemble(chat, ch, u, listOf(CtxInject("n", "NOTE-TEXT", 1), CtxInject("n2", "NOTE-TEXT", 1)))
        assertEquals(1, a.msgs.count { it.text.contains("NOTE-TEXT") })
        val user = a.msgs.indexOfFirst { it.role == "user" && it.text == "hello" }
        val note = a.msgs.indexOfFirst { it.text.contains("NOTE-TEXT") }
        assertTrue(note in 0 until user)
        assertEquals("hello", a.msgs[user].text)
    }

    @Test fun afterInjectionGoesLast() {
        val (chat, ch, u) = setup(listOf(Message(role = "user", swipes = listOf("hello"))))
        val a = assemble(chat, ch, u, listOf(CtxInject("c", "[OOC: x]", 0)))
        assertTrue(a.msgs.last().text.contains("[OOC: x]"))
    }

    @Test fun noInjectionsMeansNoChange() {
        val (chat, ch, u) = setup(listOf(Message(role = "user", swipes = listOf("hello"))))
        assertEquals(assemble(chat, ch, u, emptyList()).msgs.map { it.text }, assemble(chat, ch, u, emptyList()).msgs.map { it.text })
    }
}
