package app.polbox

import android.content.Intent
import android.net.ConnectivityManager
import android.net.LinkProperties
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.VpnService
import android.os.Build
import android.os.ParcelFileDescriptor
import android.util.Log
import io.nekohasekai.libbox.BoxService
import io.nekohasekai.libbox.InterfaceUpdateListener
import io.nekohasekai.libbox.Libbox
import io.nekohasekai.libbox.NetworkInterface
import io.nekohasekai.libbox.NetworkInterfaceIterator
import io.nekohasekai.libbox.PlatformInterface
import io.nekohasekai.libbox.TunOptions
import io.nekohasekai.libbox.WIFIState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlin.concurrent.thread
import java.net.NetworkInterface as JNetworkInterface

class PolVpnService : VpnService(), PlatformInterface {
    companion object {
        val running = MutableStateFlow(false)
        val error = MutableStateFlow("")
        private var libReady = false
    }

    private var box: BoxService? = null
    private var tun: ParcelFileDescriptor? = null
    private var netCb: ConnectivityManager.NetworkCallback? = null
    @Volatile private var starting = false
    private val cm by lazy { getSystemService(ConnectivityManager::class.java) }

    override fun onStartCommand(i: Intent?, flags: Int, id: Int): Int {
        if (i?.action == "stop") { thread { stopVpn() }; return START_NOT_STICKY }
        val cfg = i?.getStringExtra("config") ?: return START_NOT_STICKY
        if (starting || running.value) return START_NOT_STICKY
        starting = true
        thread { startCore(cfg) }
        return START_NOT_STICKY
    }

    private fun startCore(cfg: String) {
        try {
            if (!libReady) {
                Libbox.setup(filesDir.path, (getExternalFilesDir(null) ?: filesDir).path, cacheDir.path, false)
                libReady = true
            }
            val b = Libbox.newService(cfg, this)
            b.start()
            box = b
            error.value = ""; running.value = true
        } catch (e: Throwable) {
            Log.e("PolBox", "core start failed", e)
            error.value = "اتصال ناموفق بود: ${e.message}"
            stopVpn()
        } finally { starting = false }
    }

    private fun stopVpn() {
        netCb?.let { runCatching { cm.unregisterNetworkCallback(it) } }; netCb = null
        runCatching { box?.close() }; box = null
        runCatching { tun?.close() }; tun = null
        running.value = false
        stopSelf()
    }

    override fun onDestroy() {
        runCatching { box?.close() }; runCatching { tun?.close() }
        running.value = false
        super.onDestroy()
    }

    /* ---------- PlatformInterface (libbox 1.8.13) ---------- */
    override fun usePlatformAutoDetectInterfaceControl() = true
    override fun autoDetectInterfaceControl(fd: Int) { if (!protect(fd)) throw IllegalStateException("protect failed") }

    override fun openTun(options: TunOptions): Int {
        if (prepare(this) != null) throw IllegalStateException("مجوز VPN داده نشده")
        val b = Builder().setSession("PolBox").setMtu(options.getMTU())
        var it4 = options.getInet4Address()
        while (it4.hasNext()) { val a = it4.next(); b.addAddress(a.address(), a.prefix()) }
        var it6 = options.getInet6Address()
        while (it6.hasNext()) { val a = it6.next(); b.addAddress(a.address(), a.prefix()) }
        if (options.getAutoRoute()) {
            b.addDnsServer(options.getDNSServerAddress())
            val r4 = options.getInet4RouteAddress()
            if (r4.hasNext()) while (r4.hasNext()) { val a = r4.next(); b.addRoute(a.address(), a.prefix()) }
            else b.addRoute("0.0.0.0", 0)
            val r6 = options.getInet6RouteAddress()
            if (r6.hasNext()) while (r6.hasNext()) { val a = r6.next(); b.addRoute(a.address(), a.prefix()) }
            else b.addRoute("::", 0)
            val inc = options.getIncludePackage(); val exc = options.getExcludePackage()
            if (inc.hasNext()) while (inc.hasNext()) b.addAllowedApplication(inc.next())
            else {
                while (exc.hasNext()) b.addDisallowedApplication(exc.next())
                runCatching { b.addDisallowedApplication(packageName) } // ترافیک خود برنامه (پینگ، اشتراک) مستقیم برود
            }
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) b.setMetered(false)
        val p = b.establish() ?: throw IllegalStateException("ساخت تونل VPN ناموفق بود")
        tun = p
        return p.fd
    }

    override fun writeLog(message: String) { Log.d("PolBox-core", message) }
    override fun useProcFS() = Build.VERSION.SDK_INT < Build.VERSION_CODES.Q
    override fun findConnectionOwner(ipProtocol: Int, sourceAddress: String, sourcePort: Int,
                                     destinationAddress: String, destinationPort: Int): Int =
        throw UnsupportedOperationException("unsupported")
    override fun packageNameByUid(uid: Int): String =
        packageManager.getPackagesForUid(uid)?.firstOrNull() ?: throw IllegalArgumentException("not found")
    override fun uidByPackageName(packageName: String): Int =
        packageManager.getApplicationInfo(packageName, 0).uid

    override fun usePlatformDefaultInterfaceMonitor() = true
    override fun startDefaultInterfaceMonitor(listener: InterfaceUpdateListener) {
        val req = NetworkRequest.Builder()
            .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .addCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN).build()
        fun push(n: Network) {
            val name = cm.getLinkProperties(n)?.interfaceName ?: return
            val idx = runCatching { JNetworkInterface.getByName(name)?.index }.getOrNull() ?: return
            listener.updateDefaultInterface(name, idx)
        }
        val cb = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) { push(network) }
            override fun onLinkPropertiesChanged(network: Network, linkProperties: LinkProperties) { push(network) }
        }
        netCb = cb
        cm.registerNetworkCallback(req, cb)
    }
    override fun closeDefaultInterfaceMonitor(listener: InterfaceUpdateListener) {
        netCb?.let { runCatching { cm.unregisterNetworkCallback(it) } }; netCb = null
    }

    override fun usePlatformInterfaceGetter() = false
    override fun getInterfaces(): NetworkInterfaceIterator = object : NetworkInterfaceIterator {
        override fun hasNext() = false
        override fun next(): NetworkInterface? = null
    }
    override fun underNetworkExtension() = false
    override fun readWIFIState(): WIFIState? = null
}
