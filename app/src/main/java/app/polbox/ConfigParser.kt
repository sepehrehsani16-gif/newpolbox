package app.polbox

import android.util.Base64
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.net.URLDecoder
import java.net.URLEncoder
import java.util.UUID

/** ping: null = تست نشده، -2 = در حال تست، -1 = ناموفق، غیر از این = میلی‌ثانیه */
data class Server(
    val proto: String, val name: String, val host: String, val port: Int,
    val secret: String, val method: String = "",
    val params: Map<String, String> = emptyMap(), val raw: String
) {
    val id: String = UUID.randomUUID().toString()
    var ping by mutableStateOf<Int?>(null)
}

object ConfigParser {
    private fun b64(s: String) = String(
        Base64.decode(s.trim().replace('-', '+').replace('_', '/'), Base64.DEFAULT))
    private fun dec(s: String) = URLDecoder.decode(s, "UTF-8")

    fun parse(link: String): Server? = try {
        val l = link.trim()
        when {
            l.startsWith("vmess://") -> {
                val j = JSONObject(b64(l.removePrefix("vmess://")))
                Server("vmess", j.optString("ps", j.getString("add")), j.getString("add"),
                    j.get("port").toString().toInt(), j.getString("id"), "",
                    mapOf("net" to j.optString("net", "tcp"), "security" to j.optString("tls"),
                        "path" to j.optString("path"), "host" to j.optString("host"),
                        "sni" to j.optString("sni")), l)
            }
            l.startsWith("ss://") -> parseSs(l)
            l.startsWith("vless://") || l.startsWith("trojan://") -> {
                val u = URI(l)
                val q = (u.rawQuery ?: "").split("&").filter { it.contains("=") }
                    .associate { it.substringBefore("=") to dec(it.substringAfter("=")) }
                Server(u.scheme, dec(u.rawFragment ?: u.host), u.host, u.port, dec(u.rawUserInfo), "", q, l)
            }
            else -> null
        }
    } catch (e: Exception) { null }

    private fun parseSs(l: String): Server {
        var body = l.removePrefix("ss://")
        val name = dec(body.substringAfter("#", ""))
        body = body.substringBefore("#").substringBefore("?")
        val full = if (body.contains("@")) {
            val (u, h) = body.split("@", limit = 2)
            (if (u.contains(":")) u else b64(u)) + "@" + h
        } else b64(body)
        val (mp, hp) = full.split("@", limit = 2)
        val host = hp.substringBeforeLast(":")
        return Server("ss", name.ifEmpty { host }, host, hp.substringAfterLast(":").toInt(),
            mp.substringAfter(":"), mp.substringBefore(":"), emptyMap(), l)
    }
}

/** از یک Server لینک استاندارد می‌سازد (برای کانفیگ دستی و ورودی JSON) */
object LinkBuilder {
    fun toLink(s: Server): String {
        val name = URLEncoder.encode(s.name, "UTF-8").replace("+", "%20")
        return when (s.proto) {
            "vmess" -> "vmess://" + Base64.encodeToString(JSONObject()
                .put("v", "2").put("ps", s.name).put("add", s.host).put("port", s.port.toString())
                .put("id", s.secret).put("aid", "0")
                .put("net", s.params["net"] ?: s.params["type"] ?: "tcp")
                .put("tls", s.params["security"].orEmpty()).put("path", s.params["path"].orEmpty())
                .put("host", s.params["host"].orEmpty()).put("sni", s.params["sni"].orEmpty())
                .toString().toByteArray(), Base64.NO_WRAP)
            "ss" -> "ss://" + Base64.encodeToString("${s.method}:${s.secret}".toByteArray(),
                Base64.NO_WRAP or Base64.URL_SAFE or Base64.NO_PADDING) + "@${s.host}:${s.port}#$name"
            else -> {
                val q = s.params.entries.joinToString("&") { "${it.key}=${URLEncoder.encode(it.value, "UTF-8")}" }
                "${s.proto}://${URLEncoder.encode(s.secret, "UTF-8")}@${s.host}:${s.port}" +
                    (if (q.isEmpty()) "" else "?$q") + "#$name"
            }
        }
    }
}

/** ورودی JSON فرمت v2ray / Xray */
object JsonImport {
    fun parse(t: String): List<Server> {
        val arr = try {
            if (t.trim().startsWith("[")) JSONArray(t) else JSONArray().put(JSONObject(t))
        } catch (e: Exception) { return emptyList() }
        val out = mutableListOf<Server>()
        for (i in 0 until arr.length()) {
            val c = arr.optJSONObject(i) ?: continue
            val obs = c.optJSONArray("outbounds") ?: continue
            for (k in 0 until obs.length()) {
                val o = obs.optJSONObject(k) ?: continue
                val p = o.optString("protocol")
                if (p !in setOf("vless", "vmess", "trojan", "shadowsocks")) continue
                val st = o.optJSONObject("settings") ?: continue
                val v = st.optJSONArray("vnext")?.optJSONObject(0)
                    ?: st.optJSONArray("servers")?.optJSONObject(0) ?: continue
                val host = v.optString("address"); val port = v.optInt("port")
                if (host.isEmpty() || port == 0) continue
                val u = v.optJSONArray("users")?.optJSONObject(0)
                val secret = u?.optString("id") ?: v.optString("password")
                val ss = o.optJSONObject("streamSettings")
                val net = ss?.optString("network", "tcp") ?: "tcp"
                val sec = ss?.optString("security", "none") ?: "none"
                val params = mutableMapOf("type" to net, "security" to if (sec == "none") "" else sec)
                ss?.optJSONObject("wsSettings")?.let {
                    params["path"] = it.optString("path")
                    params["host"] = it.optJSONObject("headers")?.optString("Host").orEmpty()
                }
                ss?.optJSONObject("grpcSettings")?.let { params["serviceName"] = it.optString("serviceName") }
                (ss?.optJSONObject("tlsSettings") ?: ss?.optJSONObject("realitySettings"))?.let {
                    params["sni"] = it.optString("serverName"); params["pbk"] = it.optString("publicKey")
                    params["sid"] = it.optString("shortId"); params["fp"] = it.optString("fingerprint")
                }
                u?.optString("flow")?.takeIf { it.isNotEmpty() }?.let { params["flow"] = it }
                val s = Server(if (p == "shadowsocks") "ss" else p, c.optString("remarks", host), host, port,
                    secret, v.optString("method"), params.filterValues { it.isNotEmpty() }, "")
                out += s.copy(raw = LinkBuilder.toLink(s))
            }
        }
        return out
    }
}

/** total: -1 یعنی هدر حجم نبود، 0 یعنی نامحدود */
data class SubResult(val title: String?, val used: Long, val total: Long, val servers: List<Server>)

object Subscription {
    fun decode(text: String): String {
        val t = text.trim()
        return if (t.contains("://")) t
        else try { String(Base64.decode(t, Base64.DEFAULT)) } catch (e: Exception) { t }
    }

    /** اسم مجموعه وقتی خود ساب اسم نداده: بخش #name یا Sub_ + سه حرف آخر لینک */
    fun nameFor(url: String): String = try {
        val u = URI(url)
        if (!u.rawFragment.isNullOrEmpty()) URLDecoder.decode(u.rawFragment, "UTF-8")
        else u.path.orEmpty().split("/").lastOrNull { it.isNotEmpty() }
            ?.let { "Sub_" + it.filter(Char::isLetterOrDigit).takeLast(3) } ?: u.host
    } catch (e: Exception) { "Sub" }

    fun fetch(url: String): SubResult {
        val c = URL(url.substringBefore("#")).openConnection() as HttpURLConnection
        c.setRequestProperty("User-Agent", "PolBox/0.1")
        c.connectTimeout = 10000; c.readTimeout = 15000
        val body = c.inputStream.bufferedReader().use { it.readText() }
        var used = 0L; var total = -1L
        c.getHeaderField("subscription-userinfo")?.let { info ->
            val m = info.split(";").mapNotNull { p -> p.trim().split("=").takeIf { it.size == 2 } }
                .associate { it[0] to (it[1].toDoubleOrNull()?.toLong() ?: 0L) }
            used = (m["upload"] ?: 0L) + (m["download"] ?: 0L)
            total = m["total"] ?: 0L
        }
        val title = c.getHeaderField("profile-title")?.let {
            if (it.startsWith("base64:")) String(Base64.decode(it.removePrefix("base64:"), Base64.DEFAULT)) else it
        }
        val servers = decode(body).lines().mapNotNull { ConfigParser.parse(it) }
        if (servers.isEmpty()) throw IllegalStateException("empty")
        return SubResult(title, used, total, servers)
    }
}
