package com.mozkhan.shop.util

import org.json.JSONArray
import org.json.JSONObject

/**
 * A way a sale is paid. Built-ins: CASH (always on), CARD, CREDIT (on account, needs a customer).
 * Methods the shop adds ("کارت به کارت", "دستگاه ۱"…) are stored on the sale as "P:<name>", so every phone and every
 * report can show the name even if the method was later renamed or deleted on this phone.
 */
data class PayMethod(val id: String, val name: String, val enabled: Boolean = true) {
    val builtIn: Boolean get() = id == PayMethods.CASH || id == PayMethods.CARD || id == PayMethods.CREDIT || id == PayMethods.MIX
}

object PayMethods {
    const val CASH = "CASH"
    const val CARD = "CARD"
    const val CREDIT = "CREDIT"
    /** one payment split over several methods, stored as "MIX:;CASH=100000;CARD=30000" */
    const val MIX = "MIX"
    /** cheque part of a split PURCHASE payment (purchases only) */
    const val CHEQUE = "CHEQUE"
    const val PREFIX = "P:"

    val defaults = listOf(PayMethod(CASH, "نقد"), PayMethod(CARD, "کارت"), PayMethod(CREDIT, "نسیه"), PayMethod(MIX, "ترکیبی"))

    fun customId(name: String) = PREFIX + name.trim()

    /** Name of a stored payment value (works for methods this phone does not know). */
    fun label(id: String, list: List<PayMethod> = defaults): String =
        if (isMix(id)) "ترکیبی (" + parts(id, 0).keys.joinToString(" + ") { single(it, list) } + ")" else single(id, list)

    private fun single(id: String, list: List<PayMethod>): String =
        list.firstOrNull { it.id == id }?.name ?: when {
            id == CARD -> "کارت"
            id == CREDIT -> "نسیه"
            id == MIX -> "ترکیبی"
            id == CHEQUE -> "چک"
            id.startsWith(PREFIX) -> id.removePrefix(PREFIX)
            else -> "نقد"
        }

    fun isMix(payment: String) = payment.startsWith("$MIX:")

    /** A split with one method is stored as that plain method. */
    fun encode(parts: Map<String, Long>): String {
        val used = parts.filterValues { it > 0 }
        return if (used.size == 1) used.keys.first() else "$MIX:" + used.entries.joinToString("") { ";${it.key}=${it.value}" }
    }

    /** method -> amount; a plain payment is the whole [total] */
    fun parts(payment: String, total: Long): Map<String, Long> =
        if (!isMix(payment)) mapOf(payment to total)
        else payment.removePrefix("$MIX:").split(';').filter { '=' in it }
            .associate { it.substringBeforeLast('=') to (it.substringAfterLast('=').toLongOrNull() ?: 0L) }

    fun amount(payment: String, total: Long, method: String): Long = parts(payment, total)[method] ?: 0L

    /** Splits one batch payment over several purchases, filling them in order, so every total stays exact. */
    fun allocate(costs: List<Long>, parts: Map<String, Long>): List<Map<String, Long>> {
        val left = LinkedHashMap(parts)
        return costs.mapIndexed { i, cost ->
            val out = LinkedHashMap<String, Long>()
            var need = cost
            for (k in left.keys.toList()) {
                val take = if (i == costs.lastIndex) left.getValue(k) else minOf(need, left.getValue(k))
                if (take > 0) { out[k] = take; left[k] = left.getValue(k) - take; need -= take }
            }
            out
        }
    }

    fun toJson(list: List<PayMethod>): String = JSONArray().apply {
        list.forEach { put(JSONObject().put("id", it.id).put("name", it.name).put("on", it.enabled)) }
    }.toString()

    /** Tolerant: a missing / broken value gives the defaults, and the three built-ins always exist. */
    fun fromJson(s: String?): List<PayMethod> {
        val parsed = runCatching {
            val a = JSONArray(s ?: return defaults)
            (0 until a.length()).mapNotNull { i ->
                a.optJSONObject(i)?.let { o ->
                    val id = o.optString("id"); val name = o.optString("name").trim()
                    if (id.isBlank() || name.isBlank()) null else PayMethod(id, name, o.optBoolean("on", true))
                }
            }
        }.getOrNull() ?: return defaults
        val out = parsed.distinctBy { it.id }.toMutableList()
        defaults.forEach { d -> if (out.none { it.id == d.id }) out += d }
        return out.map { if (it.id == CASH) it.copy(enabled = true) else it }
    }

    /** Validation for add / rename: a non-empty name that no other method uses. */
    fun nameError(name: String, list: List<PayMethod>, exceptId: String? = null): String? {
        val n = name.trim()
        return when {
            n.isEmpty() -> "نام را وارد کنید"
            ';' in n || '=' in n -> "نشانه‌های ; و = در نام مجاز نیستند"
            n.length > 30 -> "نام کوتاه‌تری انتخاب کنید"
            list.any { it.id != exceptId && it.name.trim() == n } -> "این نام قبلاً هست"
            else -> null
        }
    }
}
