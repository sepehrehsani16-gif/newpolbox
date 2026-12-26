package app.polbox

import org.json.JSONArray
import org.json.JSONObject

/** از Server یک کانفیگ sing-box (فرمت نسخه‌ی 1.8) می‌سازد. resolvedIp: آی‌پی سرور که قبل از VPN پیدا شده. */
object ConfigBuilder {
    fun build(s: Server, resolvedIp: String? = null): String {
        val net = s.params["type"] ?: s.params["net"] ?: "tcp"
        if (net !in setOf("tcp", "ws", "grpc", "httpupgrade"))
            throw IllegalArgumentException("نوع انتقال «$net» در این هسته پشتیبانی نمی‌شود. کانفیگ دیگری را امتحان کن.")

        val ob = JSONObject().put("tag", "proxy").put("type", s.proto)
            .put("server", resolvedIp ?: s.host).put("server_port", s.port)
        when (s.proto) {
            "vless" -> { ob.put("uuid", s.secret).put("packet_encoding", "xudp")
                if (!s.params["flow"].isNullOrEmpty()) ob.put("flow", s.params["flow"]) }
            "vmess" -> ob.put("uuid", s.secret).put("security", "auto").put("alter_id", 0)
            "trojan" -> ob.put("password", s.secret)
            "ss" -> ob.put("method", s.method).put("password", s.secret)
            else -> throw IllegalArgumentException("پروتکل ${s.proto} پشتیبانی نمی‌شود")
        }

        var sec = s.params["security"].orEmpty()
        if (s.proto == "trojan" && sec.isEmpty()) sec = "tls"
        if (s.proto != "ss" && (sec == "tls" || sec == "reality")) {
            val tls = JSONObject().put("enabled", true)
                .put("server_name", s.params["sni"].takeUnless { it.isNullOrEmpty() } ?: s.host)
            if (s.params["allowInsecure"] == "1" || s.params["insecure"] == "1") tls.put("insecure", true)
            s.params["alpn"].takeUnless { it.isNullOrEmpty() }?.let { a ->
                tls.put("alpn", JSONArray(a.split(",").map { it.trim() })) }
            val fp = s.params["fp"].takeUnless { it.isNullOrEmpty() }
            if (sec == "reality") {
                tls.put("reality", JSONObject().put("enabled", true)
                    .put("public_key", s.params["pbk"].orEmpty()).put("short_id", s.params["sid"].orEmpty()))
                tls.put("utls", JSONObject().put("enabled", true).put("fingerprint", fp ?: "chrome"))
            } else if (fp != null) {
                tls.put("utls", JSONObject().put("enabled", true).put("fingerprint", fp))
            }
            ob.put("tls", tls)
        }

        val host = s.params["host"].takeUnless { it.isNullOrEmpty() } ?: s.host
        val path = s.params["path"].takeUnless { it.isNullOrEmpty() } ?: "/"
        when (net) {
            "ws" -> ob.put("transport", JSONObject().put("type", "ws").put("path", path)
                .put("headers", JSONObject().put("Host", host)))
            "grpc" -> ob.put("transport", JSONObject().put("type", "grpc")
                .put("service_name", s.params["serviceName"].orEmpty()))
            "httpupgrade" -> ob.put("transport", JSONObject().put("type", "httpupgrade")
                .put("host", host).put("path", path))
        }

        return JSONObject()
            .put("log", JSONObject().put("level", "warn"))
            .put("dns", JSONObject().put("servers", JSONArray().put(
                JSONObject().put("tag", "remote").put("address", "https://1.1.1.1/dns-query").put("detour", "proxy"))))
            .put("inbounds", JSONArray().put(JSONObject().put("type", "tun").put("tag", "tun-in")
                .put("inet4_address", "172.19.0.1/30").put("mtu", 1400)
                .put("auto_route", true).put("strict_route", false).put("stack", "system").put("sniff", true)))
            .put("outbounds", JSONArray()
                .put(ob)
                .put(JSONObject().put("type", "direct").put("tag", "direct"))
                .put(JSONObject().put("type", "dns").put("tag", "dns-out")))
            .put("route", JSONObject().put("auto_detect_interface", true).put("final", "proxy")
                .put("rules", JSONArray()
                    .put(JSONObject().put("protocol", "dns").put("outbound", "dns-out"))
                    .put(JSONObject().put("ip_is_private", true).put("outbound", "direct"))))
            .toString()
    }
}
