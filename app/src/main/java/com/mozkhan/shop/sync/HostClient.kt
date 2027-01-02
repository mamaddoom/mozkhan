package com.mozkhan.shop.sync

import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/** A refusal or failure of the shop's own server; [message] is ready to show to the user. */
class HostException(message: String) : IOException(message)

/** One document as it travels between the phone and the server. */
data class HostDoc(val coll: String, val id: String, val data: Map<String, Any?>)

data class HostPage(val docs: List<HostDoc>, val next: Long, val more: Boolean, val reset: Boolean)

/** Talks to `server/mozkhan-api/api.php` on the shop's own hosting. All calls block: use them on an IO thread. */
class HostClient(private val url: String, private val key: String, private val schema: Int) {

    fun ping(): Map<String, Long> {
        val counts = call(JSONObject().put("a", "ping")).optJSONObject("counts") ?: JSONObject()
        return counts.keys().asSequence().associateWith { counts.getLong(it) }
    }

    fun push(docs: List<HostDoc>) {
        val a = JSONArray()
        docs.forEach { a.put(encode(it)) }
        call(JSONObject().put("a", "push").put("docs", a))
    }

    fun pull(since: Long): HostPage {
        val r = call(JSONObject().put("a", "pull").put("since", since))
        val a = r.getJSONArray("docs")
        val docs = (0 until a.length()).map { i ->
            val o = a.getJSONObject(i)
            val d = o.getJSONObject("d")
            HostDoc(o.getString("c"), o.getString("id"), d.keys().asSequence().associateWith { k -> d.get(k).takeIf { it != JSONObject.NULL } })
        }
        return HostPage(docs, r.getLong("next"), r.getBoolean("more"), r.optBoolean("reset"))
    }

    private fun call(body: JSONObject): JSONObject {
        val bytes = body.put("schema", schema).toString().toByteArray()
        val c = URL(url).openConnection() as HttpURLConnection
        try {
            c.requestMethod = "POST"
            c.connectTimeout = 15_000
            c.readTimeout = 30_000
            c.doOutput = true
            // a redirect would silently turn the POST into a GET: report it instead
            c.instanceFollowRedirects = false
            c.setRequestProperty("Content-Type", "application/json; charset=utf-8")
            c.setRequestProperty("X-Mozkhan-Key", key)
            c.setFixedLengthStreamingMode(bytes.size)
            c.outputStream.use { it.write(bytes) }
            val status = c.responseCode
            val text = (if (status < 400) c.inputStream else c.errorStream)?.bufferedReader()?.use { it.readText() }.orEmpty()
            val json = runCatching { JSONObject(text) }.getOrNull()
            if (status == 200 && json?.optBoolean("ok") == true) return json
            throw HostException(explain(status, json?.optString("error").orEmpty()))
        } finally {
            c.disconnect()
        }
    }

    private fun explain(status: Int, error: String): String = when {
        status == 401 -> "کلید فروشگاه اشتباه است"
        status == 426 -> "لطفاً برنامه را به‌روزرسانی کنید؛ اطلاعات سرور با نسخهٔ جدیدتری ذخیره شده است"
        status == 404 -> "فایل api.php در این آدرس پیدا نشد"
        status in 300..399 -> "سرور به آدرس دیگری هدایت می‌کند؛ آدرس دقیق را وارد کنید (با https و بدون تغییر www)"
        error.isNotBlank() -> "خطای سرور ($status): $error"
        else -> "پاسخ سرور نامعتبر است ($status)؛ آدرس یا تنظیمات امنیتی هاست را بررسی کنید"
    }

    companion object {
        internal fun encode(d: HostDoc): JSONObject {
            val o = JSONObject()
            // NULL must be sent, not left out: otherwise a removed barcode would stay on the server
            d.data.forEach { (k, v) -> o.put(k, v ?: JSONObject.NULL) }
            return JSONObject().put("c", d.coll).put("id", d.id).put("d", o)
        }

        /** Splits an upload so no request grows beyond what shared hosting accepts. */
        internal fun chunks(docs: List<HostDoc>, maxBytes: Int = 1_000_000): List<List<HostDoc>> {
            val out = ArrayList<List<HostDoc>>()
            var part = ArrayList<HostDoc>()
            var size = 0
            for (d in docs) {
                val n = encode(d).toString().toByteArray().size
                if (part.isNotEmpty() && size + n > maxBytes) {
                    out += part; part = ArrayList(); size = 0
                }
                part.add(d)
                size += n
            }
            if (part.isNotEmpty()) out += part
            return out
        }
    }
}
