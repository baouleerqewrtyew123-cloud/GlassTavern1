package app.glasstavern

import org.junit.Assert.*
import org.junit.Test

/** Тесты версии 1.9.0 (без Android UI): цвет, кадрирование, темы, секрет Arch, шифрование ключей, шрифты. */
class Part5Test {
    private val IT = 1000

    // ---- цвет
    @Test fun hexParsingAcceptsShortLongAndAlpha() {
        assertEquals(0xFF112233L, ColorMath.parseHex("#123"))
        assertEquals(0xFFAABBCCL, ColorMath.parseHex("aabbcc"))
        assertEquals(0xFF336699L, ColorMath.parseHex("#80336699"))
        assertNull(ColorMath.parseHex("12"))
        assertNull(ColorMath.parseHex("GGGGGG"))
        assertEquals("7A8CFF", ColorMath.hex(0xFF7A8CFFL))
    }

    @Test fun hsvRoundTrips() {
        for (c in listOf(0xFF7A8CFFL, 0xFFFF0000L, 0xFF00FF00L, 0xFF1793D1L, 0xFF808080L, 0xFF000000L, 0xFFFFFFFFL)) {
            val h = ColorMath.toHsv(c)
            val back = ColorMath.fromHsv(h[0], h[1], h[2])
            for (shift in listOf(16, 8, 0)) assertTrue(Math.abs(((c shr shift) and 0xFF) - ((back shr shift) and 0xFF)) <= 1)
        }
        assertEquals(0xFFFF0000L, ColorMath.fromHsv(0f, 1f, 1f))
        assertEquals(0xFF0000FFL, ColorMath.fromHsv(240f, 1f, 1f))
    }

    // ---- кадрирование
    @Test fun clampKeepsImageOverFrame() {
        val r = CropMath.clamp(1000, 500, 300f, 1f, 9999f, 9999f)
        assertEquals(1f, r[0], 0f)
        val src = CropMath.source(1000, 500, 300f, r[0], r[1], r[2])
        assertTrue(src[0] >= -0.01f && src[1] >= -0.01f)
        assertTrue(src[0] + src[2] <= 1000.01f && src[1] + src[2] <= 500.01f)
        assertEquals(CropMath.MAX_ZOOM, CropMath.clamp(1000, 500, 300f, 99f, 0f, 0f)[0], 0f)
    }

    @Test fun centeredFrameCoversCenterOfPicture() {
        val src = CropMath.source(800, 800, 400f, 1f, 0f, 0f)
        assertEquals(0f, src[0], 0.01f); assertEquals(800f, src[2], 0.01f)
        val zoomed = CropMath.source(800, 800, 400f, 2f, 0f, 0f)
        assertEquals(200f, zoomed[0], 0.01f); assertEquals(400f, zoomed[2], 0.01f)
    }

    @Test fun zoomAroundKeepsPointFixed() {
        val t = CropMath.zoomAround(1f, 2f, 0f, 0f, 100f, 0f)
        assertEquals(-100f, t[0], 0.001f)
        assertEquals(0f, CropMath.zoomAround(1f, 3f, 0f, 0f, 0f, 0f)[0], 0f)
    }

    // ---- темы
    @Test fun atLeastThreeBlueThemesAndUniqueIds() {
        assertTrue(Themes.BLUE_IDS.size >= 3)
        assertEquals(Themes.ALL.size, Themes.ALL.map { it.id }.toSet().size)
    }

    @Test fun themeApplyIsIdempotent() {
        for (t in Themes.ALL) { val a = t.apply(Look()); assertEquals(a, t.apply(a)) }
    }

    @Test fun archSecretNeedsThreeTapsOnEveryBlueTheme() {
        val s = ArchSecret(setOf("a", "b"))
        var t = 0L
        fun tap(id: String) = s.tap(id, t.also { t += 300 })
        assertFalse(tap("a")); assertFalse(tap("a")); assertFalse(tap("a"))   // a пройдена
        assertFalse(tap("b")); assertFalse(tap("b"))
        assertFalse(tap("x"))                                                  // другая тема обрывает серию b
        assertFalse(tap("b")); assertFalse(tap("b"))                           // серия началась заново: ещё рано
        assertTrue(tap("b"))                                                   // третье подряд
    }

    @Test fun archSecretStreakExpiresOnLongPause() {
        val s = ArchSecret(setOf("a"), gapMs = 1000)
        assertFalse(s.tap("a", 0)); assertFalse(s.tap("a", 500)); assertFalse(s.tap("a", 5000))
        assertTrue(s.done.isEmpty())
        assertFalse(s.tap("a", 5200)); assertTrue(s.tap("a", 5400))
    }

    @Test fun themeFileRoundTripAndSanitize() {
        val look = Look(accent = 0x00123456, corner = 999, glassAlpha = 5f, wallpaper = "w.jpg", sheetBg = "s.jpg", lang = "en", arch = true, fontFamily = 3, fontId = "f", bgMode = 2, scrollBarWidth = 99)
        val text = Themes.exportJson(listOf("  Моя  " to look))
        assertFalse(text.contains("w.jpg")); assertFalse(text.contains("s.jpg"))
        val back = Themes.parse(text)!!.single()
        assertEquals("Моя", back.name)
        assertEquals(0xFF123456L, back.look.accent)
        assertEquals(40, back.look.corner); assertEquals(0.6f, back.look.glassAlpha, 0f)
        assertEquals("", back.look.wallpaper); assertEquals("auto", back.look.lang); assertFalse(back.look.arch)
        assertEquals(0, back.look.fontFamily); assertEquals("", back.look.fontId); assertEquals(0, back.look.bgMode)
        assertEquals(10, back.look.scrollBarWidth)
    }

    @Test fun parseRejectsForeignJson() {
        assertNull(Themes.parse("{}"))
        assertNull(Themes.parse("[1,2]"))
        assertNull(Themes.parse("not json"))
        assertNull(Themes.parse("""{"format":"other","themes":[{"name":"x"}]}"""))
    }

    @Test fun mergeKeepsLanguageArchAndFiles() {
        val cur = Look(lang = "en", arch = true, wallpaper = "mine.jpg", sheetBg = "plate.jpg", fontFamily = 1)
        val theme = Look(accent = 0xFF112233, bgMode = 2, wallpaper = "x", lang = "ru", fontFamily = 3, fontId = "gone")
        val m = Themes.merge(cur, theme) { false }
        assertEquals("en", m.lang); assertFalse(m.arch); assertEquals("mine.jpg", m.wallpaper); assertEquals("plate.jpg", m.sheetBg)
        assertEquals(0xFF112233L, m.accent)
        assertEquals(1, m.fontFamily)                                  // шрифта нет на устройстве: остаётся прежний
        assertEquals(0, Themes.merge(cur.copy(wallpaper = ""), theme) { true }.bgMode)   // обоев нет: режим «обои» не включается
    }

    // ---- шифрование API-ключей
    private fun prov(id: String = "p1", key: String = "sk-секрет", h: String = "X-Key: abc") = Provider(id = id, apiKey = key, extraHeaders = h)

    @Test fun providerKeysSealAndOpen() {
        val (_, key) = Vault.create("pw", VaultCfg(), IT)
        val p = prov()
        val s = Vault.sealKeys(p, key)
        assertTrue(Vault.keysLocked(s)); assertFalse(Vault.keysLocked(p))
        assertFalse(s.apiKey.contains("sk-")); assertTrue(s.apiKey.startsWith(Vault.KEYS))
        assertEquals(s, Vault.sealKeys(s, key))                         // повторно не шифруется
        assertEquals(p, Vault.openKeys(s, key))
        val (_, other) = Vault.create("pw", VaultCfg(), IT)
        assertTrue(Vault.keysLocked(Vault.openKeys(s, other)))          // чужой ключ не открывает
        assertTrue(Vault.keysLocked(Vault.openKeys(s.copy(id = "p2"), key)))   // блок привязан к провайдеру
        assertEquals("", Vault.sealKeys(prov(key = "", h = ""), key).apiKey)
    }

    @Test fun forDiskSealsKeysOnlyWhenOptionIsOn() {
        val (cfg, key) = Vault.create("pw", VaultCfg(), IT)
        val d = AppData(vault = cfg, providers = listOf(prov()))
        assertEquals("sk-секрет", Vault.forDisk(d, key).providers[0].apiKey)
        val on = Vault.forDisk(d.copy(vault = cfg.copy(encKeys = true)), key).providers[0]
        assertTrue(Vault.keysLocked(on))
        // без ключа (заблокировано) данные не трогаются: закрытые блоки остаются как есть
        assertEquals(on, Vault.forDisk(d.copy(vault = cfg.copy(encKeys = true), providers = listOf(on)), null).providers[0])
    }

    @Test fun gateAndKeysOptionsSurviveNewPassword() {
        val base = VaultCfg(gate = true, encKeys = true)
        val (cfg, _) = Vault.create("1234", base, IT)
        assertTrue(cfg.gate); assertTrue(cfg.encKeys); assertTrue(cfg.enabled)
    }

    // ---- шрифты
    @Test fun fontMagicAndNames() {
        fun bytes(vararg b: Int) = ByteArray(16).also { a -> b.forEachIndexed { i, v -> a[i] = v.toByte() } }
        assertTrue(FontRules.isFont(bytes(0, 1, 0, 0)))
        assertTrue(FontRules.isFont("OTTO".toByteArray().copyOf(16)))
        assertTrue(FontRules.isFont("ttcf".toByteArray().copyOf(16)))
        assertFalse(FontRules.isFont("PNG!".toByteArray().copyOf(16)))
        assertFalse(FontRules.isFont(ByteArray(3)))
        assertEquals("otf", FontRules.ext("OTTO".toByteArray().copyOf(16)))
        assertEquals("ttf", FontRules.ext(bytes(0, 1, 0, 0)))
        assertEquals("My Cool Font", FontRules.cleanName("My_Cool-Font.ttf"))
        assertEquals("Шрифт", FontRules.cleanName(".ttf"))
    }

    @Test fun oldDataStillReads() {
        val d = json.decodeFromString<AppData>("""{"look":{"dark":true},"vault":{"enabled":true}}""")
        assertTrue(d.userThemes.isEmpty() && d.fonts.isEmpty() && !d.archUnlocked)
        assertFalse(d.vault.gate); assertFalse(d.vault.encKeys); assertTrue(d.look.scrollBar)
    }
}
