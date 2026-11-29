package app.glasstavern

import org.junit.Assert.*
import org.junit.Test

/** Тесты шифрования чатов (без Android). */
class VaultTest {
    private val IT = 1000
    private fun chat(id: String = "c1", ch: String = "ch", p: String = "p", text: String = "секретный текст") =
        Chat(id = id, characterId = ch, personaId = p, title = "Тайный чат", messages = listOf(Message(role = "user", swipes = listOf(text))))

    @Test fun keyIs256BitAndRoundTrips() {
        val (cfg, key) = Vault.create("1234", VaultCfg(), IT)
        assertEquals(32, key.size)
        val b = VaultCrypto.seal(key, "привет", "a")
        assertEquals("привет", VaultCrypto.open(key, b, "a"))
        assertNull(VaultCrypto.open(key, b, "other"))
        assertNotNull(Vault.keyFor("1234", cfg)); assertNull(Vault.keyFor("1235", cfg))
        assertEquals(4, cfg.pinLen)
    }

    @Test fun stubHidesContentAndUnsealRestores() {
        val (_, key) = Vault.create("pw", VaultCfg(), IT)
        val c = chat()
        val s = Vault.stub(c, key)
        val text = json.encodeToString(Chat.serializer(), s)
        assertTrue(s.locked); assertTrue(s.messages.isEmpty())
        assertFalse(text.contains("секретный")); assertFalse(text.contains("Тайный"))
        assertEquals(c, Vault.unseal(s, key))
        val (_, other) = Vault.create("pw", VaultCfg(), IT)
        assertNull(Vault.unseal(s, other))
        assertNull(Vault.unseal(s.copy(id = "c2"), key))   // блок привязан к id чата
    }

    @Test fun forDiskSealsOnlyProtectedChats() {
        val (cfg0, key) = Vault.create("pw", VaultCfg(personas = listOf("pp"), characters = listOf("cc"), chats = listOf("c3")), IT)
        val d = AppData(vault = cfg0, chats = listOf(
            chat("c1", p = "pp"), chat("c2", ch = "cc"), chat("c3"), chat("c4")))
        val out = Vault.forDisk(d, key).chats
        assertEquals(listOf(true, true, true, false), out.map { it.locked })
        assertEquals("секретный текст", out[3].messages[0].text)
        assertTrue(out.take(3).all { it.title.isEmpty() && it.messages.isEmpty() })
        // заглушки проходят как есть
        assertEquals(out, Vault.forDisk(d.copy(chats = out), key).chats)
        // выключенное шифрование ничего не трогает
        assertEquals(d, Vault.forDisk(d.copy(vault = d.vault.copy(enabled = false)), key))
    }

    @Test fun validateRules() {
        assertNotNull(Vault.validate("12", Vault.PIN, 4))
        assertNotNull(Vault.validate("12a4", Vault.PIN, 4))
        assertNull(Vault.validate("12a4", Vault.TEXT, 4))
        assertNull(Vault.validate("1234", Vault.PIN, 4))
    }

    private fun persona(id: String = "pp") = Persona(id = id, name = "Алиса", avatar = "a.png", description = "тайное описание", personality = "тайный характер", instructions = "тайные инструкции")

    @Test fun personaStubHidesCardAndUnsealRestores() {
        val (_, key) = Vault.create("pw", VaultCfg(), IT)
        val p = persona()
        val s = Vault.stubPersona(p, key, keepIdentity = true)
        val text = json.encodeToString(Persona.serializer(), s)
        assertTrue(s.locked)
        assertFalse(text.contains("тайное")); assertFalse(text.contains("тайный")); assertFalse(text.contains("тайные"))
        assertEquals("Алиса", s.name)                      // имя и аватар нужны экрану ввода пароля
        assertEquals(p, Vault.unsealPersona(s, key))
        val (_, other) = Vault.create("pw", VaultCfg(), IT)
        assertNull(Vault.unsealPersona(s, other))
        assertNull(Vault.unsealPersona(s.copy(id = "zz"), key))   // блок привязан к id персоны
        val hidden = Vault.stubPersona(p, key, keepIdentity = false)
        assertEquals("", hidden.name); assertEquals("", hidden.avatar)
        assertEquals(p, Vault.unsealPersona(hidden, key))
    }

    @Test fun forDiskSealsProtectedPersonas() {
        val (cfg0, key) = Vault.create("pw", VaultCfg(personas = listOf("pp")), IT)
        val d = AppData(vault = cfg0, personas = listOf(persona("pp"), persona("other")))
        val out = Vault.forDisk(d, key).personas
        assertEquals(listOf(true, false), out.map { it.locked })
        assertEquals("тайное описание", out[1].description)
        assertTrue(out[0].description.isEmpty() && out[0].personality.isEmpty() && out[0].instructions.isEmpty())
        // заглушки проходят как есть; выключенное шифрование ничего не трогает
        assertEquals(out, Vault.forDisk(d.copy(personas = out), key).personas)
        assertEquals(d, Vault.forDisk(d.copy(vault = d.vault.copy(enabled = false)), key))
    }

    // ---------------------------------------------------------------- версия 1.7.0: секретный код и сбросы

    private fun fullData(): AppData {
        val ch = Character(id = "ch1", name = "Лис", avatar = "a.png", providerId = "px", presetId = "ps", gen = GenOverrides(temperature = 1.5), note = AuthorNote(enabled = true, text = "n"))
        val pe = Persona(id = "pe2", name = "Тайный", avatar = "p.png")
        val chat = Chat(id = "c1", characterId = "ch1", personaId = "pe2", providerId = "px", model = "m", gen = GenOverrides(topP = 0.5),
            note = AuthorNote(enabled = true, text = "x"), messages = listOf(Message(role = "user", swipes = listOf("секрет"))))
        return AppData(
            providers = listOf(Provider(id = "px", apiKey = "KEY", gen = GenOverrides(temperature = 0.1), extraBody = "{\"a\":1}", sendTopP = false)),
            characters = listOf(ch), personas = listOf(Persona(id = "pe1"), pe), activePersona = "pe2", chats = listOf(chat),
            presets = listOf(Preset(id = "ps", name = "мой")), lorebooks = listOf(Lorebook(id = "lb")),
            look = Look(dark = false, lang = "en", arch = true, wallpaper = "w.png", sheetBg = "s.png"),
            note = AuthorNote(enabled = true, text = "общая"), imp = ImpersonationCfg(enabled = true),
            plugins = mapOf("builtin.coin-flip" to PluginState(enabled = true, values = mapOf("x" to "1", "stat.heads" to "7"), uses = 3)),
            notes = listOf(NoteItem(id = "n1")),
            vault = VaultCfg(enabled = true, personas = listOf("pe2"), characters = listOf("ch1"), chats = listOf("c1"), bg = "v.png"),
        )
    }

    @Test fun panicCodeIsHashedAndVerified() {
        val cfg = Panic.create("0000secret", 1000)
        assertTrue(cfg.enabled); assertEquals(10, cfg.len)
        assertFalse(json.encodeToString(PanicCfg.serializer(), cfg).contains("secret"))
        assertTrue(Panic.matches("0000secret", cfg))
        assertFalse(Panic.matches("0000secreT", cfg)); assertFalse(Panic.matches("0000", cfg))
        assertFalse(Panic.matches("0000secret", PanicCfg()))
        assertNotNull(Panic.validate("123")); assertNull(Panic.validate("1234"))
    }

    @Test fun wipeErasesChatsPersonasCharactersOnly() {
        val d = fullData()
        val w = Panic.wipe(d, "Я")
        assertTrue(w.chats.isEmpty()); assertTrue(w.characters.isEmpty())
        assertEquals(1, w.personas.size); assertEquals(w.personas[0].id, w.activePersona); assertEquals("", w.personas[0].avatar)
        // остальное на месте
        assertEquals(d.providers, w.providers); assertEquals(d.presets, w.presets); assertEquals(d.lorebooks, w.lorebooks)
        assertEquals(d.look, w.look); assertEquals(d.note, w.note); assertEquals(d.plugins, w.plugins); assertEquals(d.notes, w.notes)
        assertTrue(w.vault.enabled); assertEquals(d.vault.salt, w.vault.salt)
        assertTrue(w.vault.chats.isEmpty() && w.vault.personas.isEmpty() && w.vault.characters.isEmpty())
        assertEquals(setOf("w.png", "s.png", "v.png"), Panic.keepFiles(d))
    }

    @Test fun resetPersonalTouchesOnlyOverrides() {
        val d = fullData()
        val r = Reset.personal(d)
        assertEquals("", r.chats[0].providerId); assertEquals("", r.chats[0].model); assertEquals(GenOverrides(), r.chats[0].gen); assertEquals(AuthorNote(), r.chats[0].note)
        assertEquals("pe2", r.chats[0].personaId); assertEquals(d.chats[0].messages, r.chats[0].messages)
        val c = r.characters[0]
        assertEquals("", c.providerId); assertEquals("", c.presetId); assertEquals(GenOverrides(), c.gen); assertEquals(AuthorNote(), c.note)
        assertEquals("Лис", c.name); assertEquals("a.png", c.avatar)
        assertEquals(d.look, r.look); assertEquals(d.providers, r.providers)
    }

    @Test fun resetGlobalKeepsKeysDataAndStats() {
        val d = fullData()
        val r = Reset.global(d)
        assertEquals(Look(), r.look); assertEquals(AuthorNote(), r.note); assertEquals(ImpersonationCfg(), r.imp)
        val st = r.plugins.getValue("builtin.coin-flip")
        assertFalse(st.enabled); assertEquals(mapOf("stat.heads" to "7"), st.values); assertEquals(3, st.uses)
        val p = r.providers[0]
        assertEquals("KEY", p.apiKey); assertEquals(GenOverrides(), p.gen); assertEquals("", p.extraBody); assertTrue(p.sendTopP)
        assertEquals(d.chats, r.chats); assertEquals(d.characters, r.characters); assertEquals(d.personas, r.personas)
        assertEquals(d.vault, r.vault); assertEquals(d.notes, r.notes)
    }
}
