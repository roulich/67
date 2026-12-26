package app.ghostbrowser

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.IBinder
import android.webkit.WebView
import androidx.webkit.ProxyConfig
import androidx.webkit.ProxyController
import androidx.webkit.WebViewFeature
import org.torproject.jni.TorService
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Starts the Tor Android native service in this app and exposes its SOCKS
 * listener only through a loopback CONNECT proxy installed into WebView.
 * Proxy is installed before browsing and remains pointed at loopback if Tor
 * drops, so the browser fails closed rather than falling back to direct net.
 */
class EmbeddedTorManager(
    private val context: Context,
    private val onState: (String, Boolean) -> Unit
) {
    private val proxy = TorConnectProxy()
    private val executor = Executors.newSingleThreadExecutor()
    private val started = AtomicBoolean(false)
    @Volatile private var bound = false
    @Volatile private var torService: TorService? = null

    private val connection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
            val service = (binder as? TorService.LocalBinder)?.service
            if (service == null) {
                onState("Tor service binding failed", false)
                return
            }
            torService = service
            executor.execute { waitForCircuit(service) }
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            torService = null
            proxy.setTorSocksPort(-1)
            onState("Tor disconnected — traffic blocked", false)
        }
    }

    fun start() {
        if (!started.compareAndSet(false, true)) return
        if (!WebViewFeature.isFeatureSupported(WebViewFeature.PROXY_OVERRIDE)) {
            onState("This WebView does not support safe proxy mode", false)
            return
        }
        val port = try { proxy.start() } catch (e: Exception) {
            onState("Could not start local proxy", false); return
        }
        val config = ProxyConfig.Builder()
            .addProxyRule("127.0.0.1:$port")
            .build()
        ProxyController.getInstance().setProxyOverride(config, executor) {
            onState("Starting embedded Tor…", false)
            try {
                bound = context.bindService(
                    Intent(context, TorService::class.java),
                    connection,
                    Context.BIND_AUTO_CREATE
                )
                if (!bound) onState("Could not bind embedded Tor service", false)
            } catch (e: Exception) {
                onState("Tor service error: ${e.javaClass.simpleName}", false)
            }
        }
    }

    private fun waitForCircuit(service: TorService) {
        // TorService starts the daemon on creation. Do not mark ready merely
        // because the SOCKS port exists; wait for an established circuit.
        repeat(240) {
            try {
                val port = service.socksPort
                val circuit = service.getInfo("status/circuit-established")
                if (port in 1..65535 && circuit?.trim() == "1") {
                    proxy.setTorSocksPort(port)
                    onState("Tor circuit established · traffic routed through Tor", true)
                    return
                }
            } catch (_: Exception) {
                // Keep fail-closed while Tor is bootstrapping.
            }
            try { Thread.sleep(1000) } catch (_: InterruptedException) { return }
        }
        proxy.setTorSocksPort(-1)
        onState("Tor did not establish a circuit — traffic blocked", false)
    }

    fun stop() {
        proxy.setTorSocksPort(-1)
        proxy.stop()
        if (bound) {
            try { context.unbindService(connection) } catch (_: Exception) {}
            bound = false
        }
        torService = null
        started.set(false)
        executor.shutdownNow()
    }
}
