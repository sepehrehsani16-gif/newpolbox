package app.polbox

import android.content.SharedPreferences
import androidx.compose.runtime.*
import androidx.compose.runtime.snapshots.SnapshotStateList
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import org.json.JSONArray
import org.json.JSONObject
import java.net.InetSocketAddress
import java.net.Socket
import java.util.UUID

class Group(val id: String, name: String, val url: String?) {
    var name by mutableStateOf(name)
    var used by mutableLongStateOf(0L)
    var total by mutableLongStateOf(-1L)
    var open by mutableStateOf(true)
    val servers: SnapshotStateList<Server> = mutableStateListOf()
}

suspend fun tcping(s: Server): Int = withContext(Dispatchers.IO) {
    try {
        val t = System.nanoTime()
        Socket().use { it.connect(InetSocketAddress(s.host, s.port), 3000) }
        ((System.nanoTime() - t) / 1_000_000).toInt()
    } catch (e: Exception) { -1 }
}

/** مجموعه‌ی All برای کانفیگ‌های تکی، و یک مجموعه به ازای هر لینک اشتراک (url != null) */
class Store(private val prefs: SharedPreferences) {
    val groups: SnapshotStateList<Group> = mutableStateListOf()
    var selectedId by mutableStateOf<String?>(null)

    init { load() }

    fun all() = groups.flatMap { it.servers }
    fun selected(): Server? = all().firstOrNull { it.id == selectedId } ?: all().firstOrNull()

    fun addToAll(list: List<Server>) {
        if (list.isEmpty()) return
        val g = groups.firstOrNull { it.url == null }
            ?: Group(UUID.randomUUID().toString(), "All", null).also { groups.add(0, it) }
        g.servers.addAll(list); save()
    }

    fun putSub(url: String, name: String, r: SubResult) {
        val g = groups.firstOrNull { it.url == url }
            ?: Group(UUID.randomUUID().toString(), name, url).also { groups.add(it) }
        g.name = name; g.used = r.used; g.total = r.total
        g.servers.clear(); g.servers.addAll(r.servers); save()
    }

    fun remove(ids: Set<String>) {
        groups.forEach { g -> g.servers.removeAll { it.id in ids } }
        groups.removeAll { it.servers.isEmpty() }
        save()
    }

    /** نامعتبر: پینگ ناموفق، یا آدرس/پورت خراب */
    fun removeInvalid(): Int {
        val bad = all().filter { it.ping == -1 || it.host.isBlank() || it.port !in 1..65535 }
            .map { it.id }.toSet()
        remove(bad); return bad.size
    }

    suspend fun pingAll() {
        val list = all(); list.forEach { it.ping = -2 }
        val sem = Semaphore(16)
        coroutineScope { list.map { s -> async { sem.withPermit { s.ping = tcping(s) } } }.awaitAll() }
    }

    fun save() {
        val a = JSONArray()
        groups.forEach { g ->
            a.put(JSONObject().put("id", g.id).put("name", g.name).put("url", g.url ?: JSONObject.NULL)
                .put("used", g.used).put("total", g.total).put("open", g.open)
                .put("raws", JSONArray(g.servers.map { it.raw })))
        }
        prefs.edit().putString("groups", a.toString()).putString("sel", selected()?.raw).apply()
    }

    private fun load() {
        try {
            val a = JSONArray(prefs.getString("groups", "[]"))
            for (i in 0 until a.length()) {
                val o = a.getJSONObject(i)
                val g = Group(o.getString("id"), o.getString("name"), if (o.isNull("url")) null else o.getString("url"))
                g.used = o.optLong("used"); g.total = o.optLong("total", -1); g.open = o.optBoolean("open", true)
                val raws = o.getJSONArray("raws")
                for (k in 0 until raws.length()) ConfigParser.parse(raws.getString(k))?.let { g.servers.add(it) }
                if (g.servers.isNotEmpty()) groups.add(g)
            }
            val sel = prefs.getString("sel", null)
            selectedId = all().firstOrNull { it.raw == sel }?.id
        } catch (e: Exception) { groups.clear() }
    }
}
