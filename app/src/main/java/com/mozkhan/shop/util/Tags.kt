package com.mozkhan.shop.util

/**
 * Product tags: free labels (brand, family...) used to find and group-edit products together.
 * Stored on the product as one string joined by '|'.
 *
 * Auto tagging looks for words / phrases that several product names share ("بنگ بنگ", "وینستون", "کنت")
 * and suggests them as tags; matching is whole-word, so "کنت" never matches inside another word.
 */
object Tags {
    private const val SEP = '|'

    fun parse(s: String): List<String> = s.split(SEP).map { it.trim() }.filter { it.isNotEmpty() }.distinctBy { key(it) }

    fun join(tags: List<String>): String = tags.map { clean(it) }.filter { it.isNotEmpty() }.distinctBy { key(it) }.joinToString(SEP.toString())

    /** what the user typed, trimmed, without the separator */
    fun clean(t: String): String = t.replace(SEP, ' ').replace('‌', ' ').replace('ي', 'ی').replace('ى', 'ی').replace('ك', 'ک')
        .trim().replace(Regex("\\s+"), " ")

    /** comparison key: Arabic / Persian letter variants, digits, half-spaces and case folded */
    fun key(t: String): String = words(t).joinToString(" ")

    fun words(s: String): List<String> {
        val sb = StringBuilder(s.length)
        for (c in Fmt.normalize(s).lowercase()) sb.append(
            when (c) {
                'ي', 'ى' -> 'ی'
                'ك' -> 'ک'
                'ة' -> 'ه'
                'أ', 'إ', 'آ' -> 'ا'
                '‌', '-', '_', '/', '(', ')', '[', ']', '.', '+', '*', '|', '"', '\'', '«', '»', ':' -> ' '
                else -> c
            },
        )
        return sb.split(' ', '\t', '\n').filter { it.isNotEmpty() }
    }

    fun has(tags: List<String>, tag: String): Boolean { val k = key(tag); return tags.any { key(it) == k } }

    fun add(tags: List<String>, tag: String): List<String> = if (has(tags, tag) || clean(tag).isEmpty()) tags else tags + clean(tag)

    fun remove(tags: List<String>, tag: String): List<String> { val k = key(tag); return tags.filter { key(it) != k } }

    /** true when [phrase] appears in [name] as whole consecutive words */
    fun nameHas(name: String, phrase: String): Boolean = containsSeq(words(name), words(phrase))

    private fun containsSeq(w: List<String>, p: List<String>): Boolean {
        if (p.isEmpty() || p.size > w.size) return false
        for (i in 0..w.size - p.size) if ((p.indices).all { w[i + it] == p[it] }) return true
        return false
    }

    /** words that say nothing about the brand / family: sizes, units, packaging, generic adjectives */
    private val stop = setOf(
        "و", "با", "در", "از", "به", "برای", "یا", "های", "ها", "ای",
        "عدد", "عددی", "تایی", "تا", "بسته", "پاکت", "باکس", "جعبه", "کارتن", "بطری", "قوطی", "شیشه", "پک",
        "گرم", "گرمی", "کیلو", "کیلویی", "کیلوگرم", "لیتر", "لیتری", "میل", "میلی", "سی", "سیسی", "cc", "ml", "g", "gr", "kg", "l",
        "کوچک", "بزرگ", "متوسط", "مدیوم", "جدید", "اصل", "اصلی", "ساده", "ویژه", "معمولی", "درجه", "یک", "دو", "سه",
        "نخ", "نخی", "بلند", "کوتاه", "باریک", "اسلیم", "slim", "super", "سوپر", "کینگ", "king", "size", "سایز",
        "طعم", "طعمی", "رنگ", "سفید", "مشکی", "قرمز", "آبی", "ابی", "سبز", "زرد", "طلایی", "نقره", "نقره‌ای",
        "the", "of", "and", "new", "pack", "box",
    )

    private fun useful(w: String) = w.length >= 2 && w !in stop && w.any { it.isLetter() }

    data class Suggestion(
        /** text as it appears in the product names (shown and saved) */
        val tag: String,
        /** ids of the products whose name holds it */
        val ids: List<String>,
        /** of those, how many do NOT carry the tag yet */
        val missing: Int,
    )

    class Item(val id: String, val name: String, val tags: List<String>)

    /**
     * Phrases (1 to 3 words) shared by at least [min] product names. A shorter phrase that always appears inside the same
     * longer one is dropped ("بنگ" when every such name says "بنگ بنگ"). Already-complete tags are kept (missing = 0) so
     * the screen can show them as done; sorted by how many products still need the tag, then by size.
     */
    fun suggest(items: List<Item>, min: Int = 2, max: Int = 60): List<Suggestion> {
        val byKey = HashMap<String, MutableSet<String>>()
        val shown = HashMap<String, MutableMap<String, Int>>()
        for (it in items) {
            val raw = Fmt.normalize(it.name).replace('‌', ' ').split(Regex("[\\s\\-_/().\\[\\]+*|\"'«»:]+")).filter { s -> s.isNotEmpty() }
            val w = words(it.name)
            // the original spelling is shown when it lines up word for word, otherwise the folded one
            addSeqs(w, if (raw.size == w.size) raw else w, it.id, byKey, shown)
        }
        val cands = byKey.filter { (k, ids) -> ids.size >= min && k.split(' ').let { p -> useful(p.first()) && useful(p.last()) } }
        // drop a phrase when a longer one containing it covers exactly the same products
        val keep = cands.filter { (k, ids) ->
            cands.none { (k2, ids2) -> k2 != k && k2.length > k.length && (" $k2 ").contains(" $k ") && ids2.size == ids.size }
        }
        val byId = items.associateBy { it.id }
        return keep.map { (k, ids) ->
            val tag = shown[k]!!.maxByOrNull { it.value }!!.key
            Suggestion(tag, ids.toList(), ids.count { id -> byId[id]?.tags?.let { t -> has(t, tag) } != true })
        }.sortedWith(compareByDescending<Suggestion> { it.missing > 0 }.thenByDescending { it.ids.size }.thenByDescending { it.tag.length })
            .take(max)
    }

    private fun addSeqs(w: List<String>, raw: List<String>, id: String, byKey: HashMap<String, MutableSet<String>>, shown: HashMap<String, MutableMap<String, Int>>) {
        val seen = HashSet<String>()
        for (n in 1..3) for (i in 0..w.size - n) {
            val k = w.subList(i, i + n).joinToString(" ")
            if (!seen.add(k)) continue
            byKey.getOrPut(k) { LinkedHashSet() }.add(id)
            val disp = raw.subList(i, i + n).joinToString(" ")
            shown.getOrPut(k) { HashMap() }.merge(disp, 1, Int::plus)
        }
    }

    /** tags worth offering while a product is being defined: existing tags its name contains, then the popular ones of its category */
    fun forNew(name: String, category: String, all: List<Triple<String, String, List<String>>>): List<String> {
        val known = all.flatMap { it.third }.distinctBy { key(it) }
        val inName = if (name.isBlank()) emptyList() else known.filter { nameHas(name, it) }
        val ofCat = all.filter { it.second == category }.flatMap { it.third }.groupingBy { key(it) }.eachCount()
            .entries.sortedByDescending { it.value }.mapNotNull { e -> known.firstOrNull { key(it) == e.key } }.take(8)
        return (inName + ofCat).distinctBy { key(it) }
    }
}
