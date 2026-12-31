package app.petalbook.android

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NavEntryTest {
    private fun entry(id: String, order: Any?, action: String? = null, icon: Any? = mapOf("android" to "home")) =
        mapOf("id" to id, "order" to order, "icon" to icon, "label" to mapOf("en-US" to "Home", "zh-CN" to "首页")) + (if (action != null) mapOf("action" to action) else emptyMap())

    @Test fun theyComeInTheirOrderWithTheirNames() {
        val entries = NavEntry.read(listOf(entry("b", 2, "search"), entry("a", 1)))
        assertEquals(listOf("a", "b"), entries.map { it.id })
        assertEquals("首页", entries[0].title("zh-CN"))
        assertEquals("Home", entries[0].title("en-US"))
        assertEquals("首页", entries[0].title("zh-TW"))
        val three = mapOf("id" to "a", "order" to 1, "icon" to mapOf("android" to "home"), "label" to mapOf("en-US" to "Home", "zh-CN" to "首页", "zh-TW" to "首頁"))
        assertEquals("首頁", NavEntry.read(listOf(three))[0].title("zh-TW"))
    }

    @Test fun whatCannotBeReadIsLeftOut() {
        assertEquals(listOf("a"), NavEntry.read(listOf(entry("a", 1), entry("b", null), entry("c", 3, icon = "home"), "d", null)).map { it.id })
    }
}

class WebViewVersionTest {
    @Test fun theFirstNumberDecides() {
        assertFalse(WebViewVersion.isEnough(null))
        assertFalse(WebViewVersion.isEnough("83.0.4103.106"))
        assertFalse(WebViewVersion.isEnough("139.0.7258.158"))
        assertTrue(WebViewVersion.isEnough("140.0.7339.0"))
        assertFalse(WebViewVersion.tellsBars("143.0.1"))
        assertTrue(WebViewVersion.tellsBars("144.0"))
        assertFalse(WebViewVersion.isEnough("unknown"))
    }
}
