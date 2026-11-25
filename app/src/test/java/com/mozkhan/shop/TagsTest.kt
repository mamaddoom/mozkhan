package com.mozkhan.shop

import com.mozkhan.shop.util.Tags
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TagsTest {
    private fun item(id: String, name: String, vararg tags: String) = Tags.Item(id, name, tags.toList())

    @Test
    fun parseJoinRoundTripAndDedupe() {
        assertEquals("وینستون|کنت", Tags.join(listOf(" وینستون ", "كنت", "کنت", "")))
        assertEquals(listOf("وینستون", "کنت"), Tags.parse("وینستون|کنت|وينستون"))
        assertEquals(emptyList<String>(), Tags.parse(""))
    }

    @Test
    fun wholeWordMatching() {
        assertTrue(Tags.nameHas("سیگار کنت نانو", "کنت"))
        assertFalse(Tags.nameHas("اکنت آبی", "کنت"))
        assertTrue(Tags.nameHas("بنگ‌بنگ آلبالو", "بنگ بنگ")) // half-space
        assertTrue(Tags.nameHas("WINSTON blue", "winston"))
    }

    @Test
    fun suggestsSharedBrandsAndPrefersTheLongerPhrase() {
        val items = listOf(
            item("1", "بنگ بنگ آلبالو"), item("2", "بنگ بنگ هندوانه"), item("3", "بنگ بنگ نعناع 50 گرمی"),
            item("4", "وینستون الترا"), item("5", "وینستون سوپر اسلیم"), item("6", "وینستون کامپکت"),
            item("7", "کنت نانو"), item("8", "کنت 1", "کنت"),
            item("9", "فندک کلیپر"),
        )
        val s = Tags.suggest(items).associateBy { it.tag }
        assertEquals(setOf("1", "2", "3"), s["بنگ بنگ"]!!.ids.toSet())
        assertFalse("bare 'بنگ' is covered by 'بنگ بنگ'", s.containsKey("بنگ"))
        assertEquals(3, s["وینستون"]!!.ids.size)
        assertEquals(1, s["کنت"]!!.missing)
        assertFalse("sizes / units are not tags", s.keys.any { it == "گرمی" || it == "اسلیم" })
        assertFalse("single products are not grouped", s.containsKey("کلیپر"))
    }

    @Test
    fun forNewOffersTagsFoundInTheName() {
        val all = listOf(Triple("وینستون الترا", "سیگار", listOf("وینستون")), Triple("کنت نانو", "سیگار", listOf("کنت")))
        assertEquals("وینستون", Tags.forNew("وینستون بلو", "سیگار", all).first())
    }
}
