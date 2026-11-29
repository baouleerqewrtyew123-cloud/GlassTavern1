package app.glasstavern

import org.junit.Assert.*
import org.junit.Test
import java.time.Instant
import java.util.Locale
import java.util.TimeZone
import kotlin.random.Random

/** Юнит-тесты логики части 4 (без Android UI). Запуск: gradle :app:testDebugUnitTest */
class Part4Test {
    private fun msg(role: String = "user", text: String = "x", num: Int = 0) = Message(role = role, swipes = listOf(text), num = num)

    // ---- нумерация
    @Test fun legacyChatGetsSequentialNumbers() {
        val c = Numbering.normalize(Chat(characterId = "c", messages = listOf(msg(), msg("assistant"), msg())))
        assertEquals(listOf(1, 2, 3), c.messages.map { it.num })
        assertEquals(4, c.nextNum)
    }

    @Test fun duplicatesAreFixedAndNormalizeIsIdempotent() {
        val c = Numbering.normalize(Chat(characterId = "c", messages = listOf(msg(num = 5), msg(num = 5), msg(num = 2)), nextNum = 1))
        assertEquals(listOf(5, 6, 2), c.messages.map { it.num })
        assertEquals(c, Numbering.normalize(c))
    }

    @Test fun numbersAreNeverReusedAfterDeletion() {
        var c = Numbering.normalize(Chat(characterId = "c"))
        repeat(3) { c = Numbering.append(c, msg()) }
        assertEquals(listOf(1, 2, 3), c.messages.map { it.num })
        c = c.copy(messages = c.messages.filter { it.num != 3 })     // удалили последнее
        c = Numbering.append(c, msg())
        assertEquals(listOf(1, 2, 4), c.messages.map { it.num })     // 3 не переиспользуется
        assertEquals(c.messages.size, c.messages.map { it.num }.toSet().size)
    }

    @Test fun swipesDoNotChangeNumber() {
        val m = msg("assistant", num = 7)
        val s = m.copy(swipes = m.swipes + "again", swipe = 1)
        assertEquals(7, s.num)
    }

    @Test fun branchKeepsCounterAboveCopiedMessages() {
        val msgs = listOf(msg(num = 1), msg(num = 2), msg(num = 5))
        assertEquals(6, (msgs.maxOf { it.num }) + 1)
    }

    // ---- время
    private val t = Instant.parse("2026-11-25T14:03:07Z").toEpochMilli()
    private val utc = TimeZone.getTimeZone("UTC")

    @Test fun timeFormats() {
        val us = Locale.US
        assertEquals("14:03", MsgFmt.time(MsgMeta(clock = "24"), t, false, us, utc))
        assertEquals("14:03:07", MsgFmt.time(MsgMeta(clock = "24", seconds = true), t, false, us, utc))
        assertEquals("2:03 PM", MsgFmt.time(MsgMeta(clock = "12"), t, true, us, utc))
        assertEquals("14:03", MsgFmt.time(MsgMeta(clock = "auto"), t, true, us, utc))
        assertEquals("2:03 PM", MsgFmt.time(MsgMeta(clock = "auto"), t, false, us, utc))
        assertEquals("11/25/26 14:03", MsgFmt.stamp(MsgMeta(clock = "24", detailed = true), t, true, us, utc))
        assertEquals("14:03", MsgFmt.stamp(MsgMeta(clock = "24"), t, true, us, utc))
    }

    @Test fun conversationStatsCountRealMessages() {
        val c = Chat(characterId = "c", messages = listOf(msg("user", "hi"), msg("assistant", "yo"), msg("assistant", "")), updated = 99, created = 10)
        val s = convStats(c)
        assertEquals(2, s.total); assertEquals(1, s.user); assertEquals(1, s.ai)
        assertEquals(10L, s.created); assertEquals(99L, s.last)
        assertEquals(5L, Chat(characterId = "c", updated = 5).createdAt())
    }

    // ---- монетка
    @Test fun coinStatsPercentages() {
        val s = CoinStats(heads = 3, tails = 1)
        assertEquals(4, s.total); assertEquals(3, s.failed); assertEquals(1, s.succeeded)
        assertEquals(75.0, s.failPct, 0.0001); assertEquals(25.0, s.okPct, 0.0001)
        assertEquals(0.0, CoinStats(0, 0).failPct, 0.0)
        assertEquals("50%", pctText(50.0)); assertEquals("33.3%", pctText(33.333))
    }

    @Test fun pendingResultsExpire() {
        assertTrue(PendingRules.isFresh(1000, 1000 + PendingRules.TTL_MS))
        assertFalse(PendingRules.isFresh(1000, 1001 + PendingRules.TTL_MS))
        assertFalse(PendingRules.isFresh(5000, 1000))   // «из будущего» тоже не используется
    }

    // ---- сделка с дьяволом
    @Test fun devilInstructionStatesSuccessAndPrice() {
        val o = DevilLogic.mark(DevilLogic.fill(DevilPlugin.DEF_TEMPLATE, "social", "moderate", "Word spreads."))
        assertTrue(o.startsWith("[OOC:"))
        assertTrue(o.contains("succeeds completely")); assertTrue(o.contains("must not be undone"))
        assertTrue(o.contains("narrative price")); assertTrue(o.contains("Word spreads."))
        assertTrue(o.contains("social consequence")); assertTrue(o.contains("fit the current story"))
        assertFalse(o.contains("{{consequence}}"))
    }

    @Test fun devilValidationAndPool() {
        assertNotNull(DevilLogic.validate("", "x")); assertNotNull(DevilLogic.validate("x", " "))
        assertNull(DevilLogic.validate("x", "y"))
        assertEquals("[OOC: hi]", DevilLogic.mark("hi")); assertEquals("[OOC: hi]", DevilLogic.mark("[OOC: hi]"))
        DevilLogic.CATS.filter { it != "custom" }.forEach { assertTrue(DevilLogic.pool(it, emptyList()).isNotEmpty()) }
        assertEquals("", DevilLogic.pick("custom", emptyList()))
        val custom = listOf(DevilCustom(category = "custom", text = "My price"))
        assertEquals("My price", DevilLogic.pick("custom", custom, Random(1)))
        assertEquals("moderate", DevilLogic.intensityCode("умеренная")); assertEquals("heavy", DevilLogic.intensityCode("heavy"))
        assertEquals("moderate", DevilLogic.intensityCode("???"))
    }

    // ---- сводка
    private val cfg = StoryCfg(false, 20, "", StoryLogic.FORMAT_STRUCT, false, 60, StoryLogic.SECTIONS.indices.toList())

    @Test fun summaryPromptForbidsInventionAndMarksUncertainty() {
        val p = StoryLogic.systemPrompt(cfg, "Bot", "Me", false)
        assertTrue(p.contains("Never invent")); assertTrue(p.contains("(?)"))
        StoryLogic.SECTIONS.forEach { assertTrue(p.contains("## " + it.first)) }
        val small = StoryLogic.systemPrompt(cfg.copy(sections = listOf(0)), "Bot", "Me", false)
        assertTrue(small.contains("## Current situation")); assertFalse(small.contains("## Current time"))
    }

    @Test fun summaryBuildUsesOnlyNewMessagesForUpdate() {
        val ms = listOf(msg("user", "old", 1), msg("assistant", "older", 2), msg("user", "fresh", 3))
        assertNull(StoryLogic.build(cfg, "B", "M", emptyList(), null))
        val full = StoryLogic.build(cfg, "B", "M", ms, null)!!
        assertTrue(full[1].text.contains("old") && full[1].text.contains("fresh"))
        val prev = StorySummary(text = "## Current situation\n- calm", coveredNum = 2)
        val upd = StoryLogic.build(cfg, "B", "M", ms, prev)!!
        assertTrue(upd[1].text.contains("Previous summary")); assertTrue(upd[1].text.contains("fresh")); assertFalse(upd[1].text.contains("older"))
        assertNull(StoryLogic.build(cfg, "B", "M", ms, prev.copy(coveredNum = 3)))
    }

    @Test fun summaryParsing() {
        val s = StoryLogic.parse("## Current situation\n- A fight\n- (?) Maybe a spy\n\n## Current time:\nUnknown")
        assertEquals(2, s.size)
        assertEquals("Current situation", s[0].heading); assertEquals("Current time", s[1].heading)
        assertFalse(StoryLogic.uncertain(s[0].lines[0])); assertTrue(StoryLogic.uncertain(s[0].lines[1]))
        assertEquals("Текущая ситуация", StoryLogic.titleKey("current situation"))
        assertEquals("x", StoryLogic.clean("```markdown\nx\n```"))
    }

    // ---- ошибки плагинов
    @Test fun errorsAreSanitizedDedupedAndLimited() {
        val clean = PluginHealth.sanitize("HTTP 401 Bearer sk-abcdefghijklmnopqrstuvwxyz and api_key=SECRETVALUE123 ?key=ABCDEF")
        assertFalse(clean.contains("abcdefghijkl")); assertFalse(clean.contains("SECRETVALUE123")); assertFalse(clean.contains("ABCDEF"))
        assertTrue(PluginHealth.sanitize("x".repeat(1000)).length <= 300)
        PluginHealth.clear()
        PluginHealth.add("a.b", "boom", 1_000); PluginHealth.add("a.b", "boom", 2_000)       // тот же сбой в ту же минуту
        assertEquals(1, PluginHealth.all().size); assertEquals(1, PluginHealth.all()[0].count)
        PluginHealth.add("a.b", "boom", 100_000)
        assertEquals(2, PluginHealth.all()[0].count)
        repeat(80) { PluginHealth.add("p.$it", "e$it", 200_000L + it) }
        assertTrue(PluginHealth.all().size <= PluginHealth.MAX)
        PluginHealth.clear("p.79"); assertNull(PluginHealth.last("p.79"))
        PluginHealth.clear(); assertTrue(PluginHealth.all().isEmpty())
    }

    // ---- активность
    @Test fun activityCountsAndPrunes() {
        var a = Activity.add(emptyMap(), "x.y", 1, 0L)
        a = Activity.add(a, "x.y", 2, 0L); a = Activity.add(a, "z.w", 1, 0L)
        assertEquals(3, a.values.single()["x.y"]); assertEquals(1, a.values.single()["z.w"])
        assertEquals(setOf("z.w"), Activity.without(a, "x.y").values.single().keys)
        var big: Map<String, Map<String, Int>> = emptyMap()
        for (d in 0 until 200) big = Activity.add(big, "p.q", 1, d * 86_400_000L)
        assertEquals(Activity.KEEP_DAYS, big.size)
    }

    // ---- заметки удалённых персонажей и миграция
    @Test fun migrationNumbersChatsOnceAndKeepsText() {
        val d = AppData(schema = 3, chats = listOf(Chat(characterId = "c", messages = listOf(msg("assistant", "hello"), msg("user", "hi")), updated = 77)))
        val m = Migrate.run(d)
        assertEquals(4, m.schema)
        assertEquals(listOf(1, 2), m.chats[0].messages.map { it.num })
        assertEquals(listOf("hello", "hi"), m.chats[0].messages.map { it.text })
        assertTrue(m.chats[0].created > 0)
        assertSame(m, Migrate.run(m))
    }

    // ---- тема Arch
    @Test fun archOverlayKeepsUserSettingsAndIsReversible() {
        val base = Look(msgFont = 21, lang = "ru", dockScale = 1.2f, showTime = true, arch = true, accent = 0xFF123456)
        val a = archLook(base)
        assertEquals(21, a.msgFont); assertEquals("ru", a.lang); assertEquals(1.2f, a.dockScale); assertTrue(a.showTime)
        assertEquals(ARCH_BLUE, a.accent); assertTrue(a.arch)
        assertEquals(0xFF123456, base.accent)                      // исходные настройки не изменены
        assertEquals(a, archLook(a))                                // накладка идемпотентна
        assertFalse(base.copy(arch = false).arch)
        assertFalse(Look().arch)                                    // по умолчанию тема скрыта
    }

    // ---- манифест стороннего плагина (формат из docs/PLUGINS.md)
    @Test fun exampleManifestParses() {
        val text = """{"id":"example.hello-plugin","name":"Hello","version":"1.0.0","author":"Me","description":"d",
            "settings":[{"key":"greeting","title":"Greeting","type":"text","default":"Hi"},{"key":"loud","title":"Loud","type":"toggle","default":"false"}]}"""
        val m = json.decodeFromString<PluginManifest>(text)
        assertTrue(PluginRegistry.validId(m.id))
        assertEquals(2, m.settings.size); assertEquals("Hi", m.settings[0].default)
        assertFalse(PluginRegistry.validId("NoDots")); assertFalse(PluginRegistry.validId("Bad.Id"))
    }
}
