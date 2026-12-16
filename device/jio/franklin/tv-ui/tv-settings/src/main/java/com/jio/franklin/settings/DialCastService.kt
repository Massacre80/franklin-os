package com.jio.franklin.settings

import android.app.ActivityManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.net.ConnectivityManager
import android.net.LinkProperties
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.Uri
import android.net.wifi.WifiManager
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.util.Log
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.DatagramPacket
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.MulticastSocket
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ExecutorService
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.SynchronousQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

/**
 * Lightweight, standards-compliant DIAL 2.1 Cast receiver service for Franklin OS.
 *
 * Runs alongside Google's MediaShell (`com.google.android.apps.mediashell`, ports 8008/8009)
 * on its own HTTP port (52235) and shares SSDP multicast (`239.255.255.250:1900` via
 * `SO_REUSEADDR`) with a distinct device UUID.
 *
 * Enables phone apps that support DIAL (YouTube, YouTube Music, Netflix) to discover and
 * launch native Android TV apps over the local network without requiring Google Cast DCS
 * server whitelisting for the device's hardware Cast ICA.
 */
class DialCastService : Service() {

    private data class DialAppSpec(
        val dialName: String,
        val candidatePackages: List<String>,
        val isNetflix: Boolean = false,
        val defaultThemeParam: String? = null,
    )

    private data class ActiveAppState(
        val packageName: String,
        val launchedAtMs: Long,
        val additionalData: ConcurrentHashMap<String, String> = ConcurrentHashMap(),
    )

    private val running = AtomicBoolean(false)
    private val bootId = AtomicInteger(1)

    @Volatile private var multicastLock: WifiManager.MulticastLock? = null
    @Volatile private var ssdpSocket: MulticastSocket? = null
    @Volatile private var httpServer: ServerSocket? = null
    @Volatile private var ssdpThread: Thread? = null
    @Volatile private var httpAcceptThread: Thread? = null
    @Volatile private var httpWorkers: ExecutorService? = null
    @Volatile private var networkCallback: ConnectivityManager.NetworkCallback? = null
    @Volatile private var currentLocalIp: String? = null
    @Volatile private var currentInterface: NetworkInterface? = null
    @Volatile private var cachedFgPackage: String? = null
    @Volatile private var cachedFgTimestampMs: Long = 0L

    private val activeApps = ConcurrentHashMap<String, ActiveAppState>()

    private val supportedApps = linkedMapOf(
        "YouTube" to DialAppSpec(
            dialName = "YouTube",
            candidatePackages = listOf(
                "com.google.android.youtube.tv",
                "com.teamsmart.videomanager.tv",
                "com.liskovsoft.smarttubetv.beta",
            ),
        ),
        "YouTubeMusic" to DialAppSpec(
            dialName = "YouTubeMusic",
            candidatePackages = listOf(
                "com.google.android.youtube.tvmusic",
                "com.google.android.youtube.tv",
            ),
            defaultThemeParam = "m",
        ),
        "Netflix" to DialAppSpec(
            dialName = "Netflix",
            candidatePackages = listOf("com.netflix.ninja"),
            isNetflix = true,
        ),
    )

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        startForegroundNotification()
        if (!isEnabled(this)) {
            Log.i(TAG, "DIAL Cast disabled by user preference; stopping")
            stopSelf()
            return
        }
        startServer()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP || !isEnabled(this)) {
            stopServer()
            stopSelf()
            return START_NOT_STICKY
        }
        if (!running.get()) {
            startServer()
        } else {
            refreshNetworkState(announce = true)
        }
        return START_STICKY
    }

    override fun onDestroy() {
        stopServer()
        super.onDestroy()
    }

    private fun startForegroundNotification() {
        val nm = getSystemService(NotificationManager::class.java)
        if (nm != null && nm.getNotificationChannel(CHANNEL_ID) == null) {
            val ch = NotificationChannel(
                CHANNEL_ID,
                "TV Cast (DIAL)",
                NotificationManager.IMPORTANCE_MIN,
            ).apply {
                description = "Allows YouTube and Netflix on your phone to cast to this TV"
                setShowBadge(false)
            }
            nm.createNotificationChannel(ch)
        }
        val notif = Notification.Builder(this, CHANNEL_ID)
            .setContentTitle("TV Cast ready")
            .setContentText("YouTube & Netflix DIAL receiver active")
            .setSmallIcon(android.R.drawable.stat_sys_data_bluetooth)
            .setOngoing(true)
            .build()
        startForeground(
            NOTIFICATION_ID,
            notif,
            ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE,
        )
    }

    private fun startServer() {
        if (!running.compareAndSet(false, true)) return
        Log.i(TAG, "Starting Franklin DIAL 2.1 Cast service (port $HTTP_PORT)")

        registerNetworkCallback()
        refreshNetworkState(announce = false)

        // Zero idle worker threads when no phone is querying DIAL; scale up to 4 on demand.
        httpWorkers = ThreadPoolExecutor(
            0,
            HTTP_WORKER_THREADS,
            30L,
            TimeUnit.SECONDS,
            SynchronousQueue(),
        ) { r ->
            Thread(r, "FranklinDialHttpWorker").apply { isDaemon = true }
        }

        httpAcceptThread = Thread(::runHttpAcceptLoop, "FranklinDialHttpAccept").apply {
            isDaemon = true
            start()
        }
        ssdpThread = Thread(::runSsdpLoop, "FranklinDialSsdp").apply {
            isDaemon = true
            start()
        }
    }

    private fun stopServer() {
        if (!running.compareAndSet(true, false)) return
        Log.i(TAG, "Stopping Franklin DIAL Cast service")

        sendSsdpByeBye()
        unregisterNetworkCallback()
        runCatching { ssdpSocket?.close() }
        ssdpSocket = null
        runCatching { httpServer?.close() }
        httpServer = null
        httpWorkers?.shutdownNow()
        httpWorkers = null
        ssdpThread?.interrupt()
        ssdpThread = null
        httpAcceptThread?.interrupt()
        httpAcceptThread = null
        releaseMulticastLock()
    }

    private fun acquireMulticastLock() {
        runCatching {
            val wm = applicationContext.getSystemService(WifiManager::class.java)
            if (wm != null && multicastLock == null) {
                multicastLock = wm.createMulticastLock("FranklinDialSsdp").apply {
                    setReferenceCounted(false)
                    acquire()
                }
            }
        }.onFailure { Log.w(TAG, "Failed to acquire Wi-Fi MulticastLock", it) }
    }

    private fun releaseMulticastLock() {
        runCatching {
            multicastLock?.let { if (it.isHeld) it.release() }
        }
        multicastLock = null
    }

    private fun registerNetworkCallback() {
        val cm = getSystemService(ConnectivityManager::class.java) ?: return
        val cb = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                refreshNetworkState(announce = true)
            }

            override fun onLinkPropertiesChanged(network: Network, linkProperties: LinkProperties) {
                refreshNetworkState(announce = true)
            }

            override fun onLost(network: Network) {
                refreshNetworkState(announce = false)
            }
        }
        networkCallback = cb
        val req = NetworkRequest.Builder()
            .addCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
            .build()
        runCatching { cm.registerNetworkCallback(req, cb) }
            .onFailure { Log.w(TAG, "registerNetworkCallback failed", it) }
    }

    private fun unregisterNetworkCallback() {
        val cb = networkCallback ?: return
        networkCallback = null
        runCatching {
            getSystemService(ConnectivityManager::class.java)?.unregisterNetworkCallback(cb)
        }
    }

    private fun refreshNetworkState(announce: Boolean) {
        val resolved = resolvePrimaryIpv4()
        val prevIp = currentLocalIp
        currentLocalIp = resolved?.first
        currentInterface = resolved?.second
        // Only hold the Wi-Fi MulticastLock while a Wi-Fi interface is actually active.
        val isWifi = currentInterface?.name?.startsWith("wlan") == true
        if (isWifi) acquireMulticastLock() else releaseMulticastLock()

        if (currentLocalIp != null && currentLocalIp != prevIp) {
            bootId.incrementAndGet()
            Log.i(TAG, "DIAL network address updated: $currentLocalIp (${currentInterface?.name})")
            rejoinMulticastGroup()
            if (announce) {
                sendSsdpAliveAsync()
            }
        }
    }

    private fun resolvePrimaryIpv4(): Pair<String, NetworkInterface>? {
        // Prefer the active default network's IPv4 address (Wi-Fi or Ethernet).
        val cm = getSystemService(ConnectivityManager::class.java)
        val activeNet = cm?.activeNetwork
        val lp = if (activeNet != null) cm.getLinkProperties(activeNet) else null
        if (lp != null) {
            val v4 = lp.linkAddresses
                .map { it.address }
                .firstOrNull { it is Inet4Address && !it.isLoopbackAddress && !it.isLinkLocalAddress }
            if (v4 != null) {
                val nif = runCatching {
                    lp.interfaceName?.let { NetworkInterface.getByName(it) }
                        ?: NetworkInterface.getByInetAddress(v4)
                }.getOrNull()
                if (nif != null) return v4.hostAddress!! to nif
            }
        }
        // Fallback: enumerate up non-loopback interfaces (prefer wlan0 / eth0).
        val ifaces = runCatching { NetworkInterface.getNetworkInterfaces()?.toList() }.getOrNull().orEmpty()
        val candidates = mutableListOf<Pair<String, NetworkInterface>>()
        for (nif in ifaces) {
            if (!nif.isUp || nif.isLoopback || nif.isVirtual) continue
            val addr = nif.inetAddresses.toList()
                .firstOrNull { it is Inet4Address && !it.isLoopbackAddress && !it.isLinkLocalAddress }
                ?: continue
            candidates.add(addr.hostAddress!! to nif)
        }
        return candidates.firstOrNull { it.second.name.startsWith("wlan") || it.second.name.startsWith("eth") }
            ?: candidates.firstOrNull()
    }

    private fun rejoinMulticastGroup() {
        val sock = ssdpSocket ?: return
        val nif = currentInterface ?: return
        runCatching {
            sock.joinGroup(InetSocketAddress(InetAddress.getByName(SSDP_ADDR), SSDP_PORT), nif)
        }.onFailure {
            Log.d(TAG, "Multicast join on ${nif.name}: ${it.message}")
        }
    }

    private fun runSsdpLoop() {
        while (running.get()) {
            var sock: MulticastSocket? = null
            try {
                // Blocking receive (soTimeout = 0): zero periodic wakeups / 0% CPU while idle.
                // stopServer() closes ssdpSocket, unblocking receive() immediately.
                sock = MulticastSocket(null).apply {
                    reuseAddress = true
                    bind(InetSocketAddress(SSDP_PORT))
                }
                ssdpSocket = sock
                val group = InetSocketAddress(InetAddress.getByName(SSDP_ADDR), SSDP_PORT)
                val nif = currentInterface ?: resolvePrimaryIpv4()?.also {
                    currentLocalIp = it.first
                    currentInterface = it.second
                    if (it.second.name.startsWith("wlan")) acquireMulticastLock()
                }?.second
                if (nif != null) {
                    runCatching { sock.joinGroup(group, nif) }
                        .onFailure { sock.joinGroup(InetAddress.getByName(SSDP_ADDR)) }
                } else {
                    sock.joinGroup(InetAddress.getByName(SSDP_ADDR))
                }
                Log.i(TAG, "SSDP listener bound on $SSDP_ADDR:$SSDP_PORT (ip=$currentLocalIp)")
                sendSsdpAlive(sock)

                val buf = ByteArray(2048)
                while (running.get() && !sock.isClosed) {
                    val pkt = DatagramPacket(buf, buf.size)
                    sock.receive(pkt)
                    val msg = String(pkt.data, pkt.offset, pkt.length, StandardCharsets.UTF_8)
                    if (!msg.startsWith("M-SEARCH", ignoreCase = true)) continue
                    handleMsSearch(sock, pkt.address, pkt.port, msg)
                }
            } catch (e: IOException) {
                if (running.get()) {
                    Log.w(TAG, "SSDP socket loop error; retrying in 3s: ${e.message}")
                    try { Thread.sleep(3000) } catch (_: InterruptedException) { break }
                }
            } finally {
                runCatching { sock?.close() }
                if (ssdpSocket === sock) ssdpSocket = null
            }
        }
    }

    private fun handleMsSearch(sock: MulticastSocket, remoteAddr: InetAddress, remotePort: Int, msg: String) {
        val headers = parseHeaders(msg)
        val man = headers["man"] ?: return
        if (!man.contains("ssdp:discover", ignoreCase = true)) return
        val st = headers["st"]?.trim() ?: return
        val matchesDial = st.equals(DIAL_ST, ignoreCase = true) ||
            st.equals(DIAL_DEVICE_TYPE, ignoreCase = true) ||
            st.equals("ssdp:all", ignoreCase = true) ||
            st.equals("upnp:rootdevice", ignoreCase = true)
        if (!matchesDial) return

        val ip = currentLocalIp ?: resolvePrimaryIpv4()?.also {
            currentLocalIp = it.first
            currentInterface = it.second
        }?.first ?: return

        val responseSt = if (st.equals(DIAL_DEVICE_TYPE, ignoreCase = true)) DIAL_DEVICE_TYPE else DIAL_ST
        val uuid = deviceUuid()
        val reply = buildString {
            append("HTTP/1.1 200 OK\r\n")
            append("LOCATION: http://$ip:$HTTP_PORT/dd.xml\r\n")
            append("CACHE-CONTROL: max-age=1800\r\n")
            append("EXT:\r\n")
            append("BOOTID.UPNP.ORG: ${bootId.get()}\r\n")
            append("CONFIGID.UPNP.ORG: 1\r\n")
            append("SERVER: Linux/5.15 UPnP/1.1 FranklinDIAL/1.0\r\n")
            append("ST: $responseSt\r\n")
            append("USN: uuid:$uuid::$responseSt\r\n")
            append("\r\n")
        }.toByteArray(StandardCharsets.UTF_8)

        runCatching {
            sock.send(DatagramPacket(reply, reply.size, remoteAddr, remotePort))
        }.onFailure {
            Log.d(TAG, "SSDP M-SEARCH reply to $remoteAddr:$remotePort failed: ${it.message}")
        }
    }

    private fun sendSsdpAliveAsync() {
        val sock = ssdpSocket ?: return
        runCatching { httpWorkers?.execute { sendSsdpAlive(sock) } }
    }

    private fun sendSsdpAlive(sock: MulticastSocket) {
        val ip = currentLocalIp ?: return
        val uuid = deviceUuid()
        val packetBytes = buildString {
            append("NOTIFY * HTTP/1.1\r\n")
            append("HOST: $SSDP_ADDR:$SSDP_PORT\r\n")
            append("CACHE-CONTROL: max-age=1800\r\n")
            append("LOCATION: http://$ip:$HTTP_PORT/dd.xml\r\n")
            append("NT: $DIAL_ST\r\n")
            append("NTS: ssdp:alive\r\n")
            append("SERVER: Linux/5.15 UPnP/1.1 FranklinDIAL/1.0\r\n")
            append("USN: uuid:$uuid::$DIAL_ST\r\n")
            append("BOOTID.UPNP.ORG: ${bootId.get()}\r\n")
            append("\r\n")
        }.toByteArray(StandardCharsets.UTF_8)
        runCatching {
            val dest = InetAddress.getByName(SSDP_ADDR)
            sock.send(DatagramPacket(packetBytes, packetBytes.size, dest, SSDP_PORT))
        }
    }

    private fun sendSsdpByeBye() {
        val sock = ssdpSocket ?: return
        val uuid = deviceUuid()
        val packetBytes = buildString {
            append("NOTIFY * HTTP/1.1\r\n")
            append("HOST: $SSDP_ADDR:$SSDP_PORT\r\n")
            append("NT: $DIAL_ST\r\n")
            append("NTS: ssdp:byebye\r\n")
            append("USN: uuid:$uuid::$DIAL_ST\r\n")
            append("BOOTID.UPNP.ORG: ${bootId.get()}\r\n")
            append("\r\n")
        }.toByteArray(StandardCharsets.UTF_8)
        runCatching {
            val dest = InetAddress.getByName(SSDP_ADDR)
            sock.send(DatagramPacket(packetBytes, packetBytes.size, dest, SSDP_PORT))
        }
    }

    private fun runHttpAcceptLoop() {
        while (running.get()) {
            var server: ServerSocket? = null
            try {
                // Blocking accept (soTimeout = 0): zero periodic wakeups / 0% CPU while idle.
                // stopServer() closes httpServer, unblocking accept() immediately.
                server = ServerSocket().apply {
                    reuseAddress = true
                    bind(InetSocketAddress(HTTP_PORT))
                }
                httpServer = server
                Log.i(TAG, "DIAL HTTP server listening on port $HTTP_PORT")
                while (running.get() && !server.isClosed) {
                    val client = server.accept()
                    val workers = httpWorkers
                    if (workers == null || workers.isShutdown) {
                        runCatching { client.close() }
                        break
                    }
                    try {
                        workers.execute { handleHttpClient(client) }
                    } catch (_: RejectedExecutionException) {
                        runCatching { client.close() }
                    }
                }
            } catch (e: IOException) {
                if (running.get()) {
                    Log.w(TAG, "HTTP accept loop error; retrying in 3s: ${e.message}")
                    try { Thread.sleep(3000) } catch (_: InterruptedException) { break }
                }
            } finally {
                runCatching { server?.close() }
                if (httpServer === server) httpServer = null
            }
        }
    }

    private fun handleHttpClient(socket: Socket) {
        socket.use { sock ->
            try {
                sock.soTimeout = 5000
                val input = BufferedInputStream(sock.getInputStream())
                val rawHeaders = readHttpHeaderBlock(input) ?: return
                val lines = rawHeaders.split("\r\n")
                if (lines.isEmpty()) return
                val reqParts = lines[0].split(" ")
                if (reqParts.size < 2) return
                val method = reqParts[0].uppercase(Locale.US)
                val rawTarget = reqParts[1]
                val path = rawTarget.substringBefore('?').replace(Regex("/+"), "/")

                val headers = HashMap<String, String>()
                for (i in 1 until lines.size) {
                    val colon = lines[i].indexOf(':')
                    if (colon > 0) {
                        headers[lines[i].substring(0, colon).trim().lowercase(Locale.US)] =
                            lines[i].substring(colon + 1).trim()
                    }
                }
                val isChunked = headers["transfer-encoding"]?.contains("chunked", ignoreCase = true) == true
                val contentLength = headers["content-length"]?.toIntOrNull()?.coerceIn(0, MAX_BODY_BYTES) ?: 0
                val bodyBytes = when {
                    isChunked -> readChunkedBody(input, MAX_BODY_BYTES)
                    contentLength > 0 -> readExact(input, contentLength)
                    else -> ByteArray(0)
                }
                val body = String(bodyBytes, StandardCharsets.UTF_8)
                val origin = headers["origin"]

                val localIp = sock.localAddress?.hostAddress
                    ?.takeIf { !it.startsWith("127.") && it != "0.0.0.0" }
                    ?: currentLocalIp
                    ?: resolvePrimaryIpv4()?.first
                    ?: "127.0.0.1"

                when {
                    method == "OPTIONS" -> sendResponse(
                        sock, 200, "OK", ByteArray(0), null,
                        extraHeaders = corsHeaders(origin, includePreflight = true),
                    )
                    method == "GET" && (path == "/dd.xml" || path == "/ssdp/device-desc.xml") -> {
                        val xml = buildDeviceDescriptionXml().toByteArray(StandardCharsets.UTF_8)
                        sendResponse(
                            sock, 200, "OK", xml, "application/xml; charset=\"utf-8\"",
                            extraHeaders = mapOf(
                                "Application-URL" to "http://$localIp:$HTTP_PORT/apps/",
                                "Access-Control-Allow-Origin" to (origin ?: "*"),
                            ),
                        )
                    }
                    path.startsWith("/apps/") -> handleAppsEndpoint(
                        sock = sock,
                        method = method,
                        path = path,
                        body = body,
                        origin = origin,
                        localIp = localIp,
                        remoteAddr = sock.inetAddress,
                    )
                    else -> sendResponse(sock, 404, "Not Found", ByteArray(0), null, corsHeaders(origin))
                }
            } catch (e: IOException) {
                Log.d(TAG, "HTTP client I/O closed: ${e.message}")
            } catch (t: Throwable) {
                Log.w(TAG, "HTTP client handling error", t)
            }
        }
    }

    private fun handleAppsEndpoint(
        sock: Socket,
        method: String,
        path: String,
        body: String,
        origin: String?,
        localIp: String,
        remoteAddr: InetAddress?,
    ) {
        val rest = path.removePrefix("/apps/").trimEnd('/')
        val segments = rest.split('/').filter { it.isNotEmpty() }
        if (segments.isEmpty()) {
            sendResponse(sock, 404, "Not Found", ByteArray(0), null, corsHeaders(origin))
            return
        }
        val appName = segments[0]
        val sub = segments.getOrNull(1)
        val spec = supportedApps[appName]
        val installedPkg = spec?.let { findInstalledPackage(it) }
        if (spec == null || installedPkg == null) {
            sendResponse(sock, 404, "Not Found", ByteArray(0), null, corsHeaders(origin))
            return
        }

        // POST /apps/<App>/dial_data — local app posts screenId/loungeToken back per DIAL 2.1 §6.4
        if (sub == "dial_data" && method == "POST") {
            if (!isLocalClient(remoteAddr, localIp)) {
                sendResponse(sock, 403, "Forbidden", ByteArray(0), null, corsHeaders(origin))
                return
            }
            val state = activeApps.computeIfAbsent(appName) {
                ActiveAppState(installedPkg, System.currentTimeMillis())
            }
            parseFormEncoded(body).forEach { (k, v) ->
                if (k.isNotBlank()) state.additionalData[k] = v
            }
            Log.i(TAG, "DIAL additionalData updated for $appName: keys=${state.additionalData.keys}")
            sendResponse(sock, 200, "OK", ByteArray(0), null, corsHeaders(origin))
            return
        }

        // DELETE /apps/<App>/run — stop / hide the app
        if (sub == "run" && method == "DELETE") {
            stopDialApp(spec, installedPkg)
            activeApps.remove(appName)
            sendResponse(sock, 200, "OK", ByteArray(0), null, corsHeaders(origin))
            return
        }

        // GET /apps/<App> — return DIAL 2.1 application state XML
        if (sub == null && method == "GET") {
            val isRunning = isPackageForegroundOrActive(installedPkg, appName)
            if (!isRunning) {
                activeApps.remove(appName)
            }
            val addData = if (isRunning) activeApps[appName]?.additionalData.orEmpty() else emptyMap()
            val xml = buildAppStatusXml(spec.dialName, isRunning, addData).toByteArray(StandardCharsets.UTF_8)
            sendResponse(
                sock, 200, "OK", xml, "application/xml; charset=\"utf-8\"",
                extraHeaders = corsHeaders(origin) + ("Cache-Control" to "no-cache"),
            )
            return
        }

        // POST /apps/<App> — launch or pass DIAL payload to native Android TV app
        if (sub == null && method == "POST") {
            val wasRunning = isPackageForegroundOrActive(installedPkg, appName)
            val launched = launchDialApp(spec, installedPkg, body, wasRunning)
            if (!launched) {
                sendResponse(sock, 503, "Service Unavailable", ByteArray(0), null, corsHeaders(origin))
                return
            }
            activeApps[appName] = ActiveAppState(
                packageName = installedPkg,
                launchedAtMs = System.currentTimeMillis(),
                additionalData = activeApps[appName]?.additionalData ?: ConcurrentHashMap(),
            )
            val statusCode = if (wasRunning) 200 else 201
            val statusText = if (wasRunning) "OK" else "Created"
            sendResponse(
                sock, statusCode, statusText, ByteArray(0), null,
                extraHeaders = corsHeaders(origin) + (
                    "LOCATION" to "http://$localIp:$HTTP_PORT/apps/${spec.dialName}/run"
                ),
            )
            return
        }

        sendResponse(sock, 405, "Method Not Allowed", ByteArray(0), null, corsHeaders(origin))
    }

    private fun launchDialApp(
        spec: DialAppSpec,
        pkg: String,
        postBody: String,
        wasRunning: Boolean,
    ): Boolean {
        // DIAL 2.1 §6.4: pass loopback URL so the TV app posts screenId/loungeToken locally
        // (avoids Chromium/Cobalt Private Network Access blocks and survives DHCP IP changes).
        val dialDataUrl = "http://127.0.0.1:$HTTP_PORT/apps/${spec.dialName}/dial_data"
        return runCatching {
            val intent = if (spec.isNetflix) {
                Intent("com.netflix.action.DIAL_START").apply {
                    setClassName(pkg, "$pkg.MainActivity")
                    if (postBody.isNotBlank()) {
                        putExtra("com.netflix.extra.DIAL_PARAM", postBody)
                    }
                    putExtra("com.netflix.extra.DIAL_PARAM_URL", dialDataUrl)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                }
            } else {
                val queryParts = mutableListOf<String>()
                if (wasRunning) queryParts += "inApp=true"
                queryParts += "launch=dial"
                if (spec.defaultThemeParam != null && !postBody.contains("theme=")) {
                    queryParts += "theme=${spec.defaultThemeParam}"
                }
                val trimmedBody = postBody.trim().trimStart('?', '&')
                if (trimmedBody.isNotEmpty()) {
                    queryParts += trimmedBody
                }
                if (!trimmedBody.contains("additionalDataUrl=")) {
                    queryParts += "additionalDataUrl=${URLEncoder.encode(dialDataUrl, "UTF-8")}"
                }
                val uri = Uri.parse("https://www.youtube.com/tv?${queryParts.joinToString("&")}")
                Log.i(TAG, "DIAL launching $pkg (${spec.dialName}, inApp=$wasRunning)")
                Intent(Intent.ACTION_VIEW, uri).apply {
                    setPackage(pkg)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                }
            }
            startActivity(intent)
            true
        }.onFailure {
            Log.e(TAG, "DIAL launch failed for ${spec.dialName} ($pkg)", it)
        }.getOrDefault(false)
    }

    private fun stopDialApp(spec: DialAppSpec, pkg: String) {
        runCatching {
            if (spec.isNetflix) {
                sendBroadcast(Intent("com.netflix.action.DIAL_STOP").setPackage(pkg))
            }
            val am = getSystemService(ActivityManager::class.java)
            // Privileged forceStopPackage cleanly terminates the active DIAL session; fallback to Home.
            val m = ActivityManager::class.java.getMethod("forceStopPackage", String::class.java)
            m.invoke(am, pkg)
        }.onFailure {
            runCatching {
                startActivity(
                    Intent(Intent.ACTION_MAIN)
                        .addCategory(Intent.CATEGORY_HOME)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                )
            }
        }
    }

    private fun findInstalledPackage(spec: DialAppSpec): String? {
        val pm = packageManager
        for (pkg in spec.candidatePackages) {
            val ok = runCatching {
                pm.getPackageInfo(pkg, PackageManager.PackageInfoFlags.of(0))
                true
            }.getOrDefault(false)
            if (ok) return pkg
        }
        return null
    }

    private fun isPackageForegroundOrActive(pkg: String, appName: String): Boolean {
        // 1. Check real foreground activity via UsageStatsManager (privileged PACKAGE_USAGE_STATS).
        val topPkg = currentForegroundPackage()
        if (topPkg != null) {
            return topPkg == pkg
        }
        // 2. Fallback: recently launched via DIAL within 15 seconds while activity resumes.
        val state = activeApps[appName] ?: return false
        return state.packageName == pkg && (System.currentTimeMillis() - state.launchedAtMs) < 15_000L
    }

    private fun currentForegroundPackage(): String? {
        val now = System.currentTimeMillis()
        // Memoize for 1s so concurrent phone polls don't hammer UsageStatsManager binder IPC.
        if (now - cachedFgTimestampMs < 1_000L) {
            return cachedFgPackage
        }
        val usm = getSystemService(UsageStatsManager::class.java) ?: return null
        val events = runCatching { usm.queryEvents(now - 120_000L, now) }.getOrNull() ?: return null
        val event = UsageEvents.Event()
        var lastResumed: String? = null
        while (events.hasNextEvent()) {
            events.getNextEvent(event)
            if (event.eventType == UsageEvents.Event.ACTIVITY_RESUMED) {
                lastResumed = event.packageName
            }
        }
        if (lastResumed != null) {
            cachedFgPackage = lastResumed
        }
        cachedFgTimestampMs = now
        return cachedFgPackage
    }

    private fun isLocalClient(remoteAddr: InetAddress?, localIp: String): Boolean {
        val host = remoteAddr?.hostAddress ?: return false
        return remoteAddr.isLoopbackAddress || host == localIp || host == "127.0.0.1" || host == "::1"
    }

    private fun deviceUuid(): String {
        val androidId = runCatching {
            Settings.Secure.getString(contentResolver, Settings.Secure.ANDROID_ID)
        }.getOrNull().orEmpty().ifBlank { Build.MODEL }
        return UUID.nameUUIDFromBytes("franklin-dial-$androidId".toByteArray(StandardCharsets.UTF_8)).toString()
    }

    private fun friendlyName(): String {
        val custom = runCatching {
            Settings.Global.getString(contentResolver, Settings.Global.DEVICE_NAME)
        }.getOrNull()?.trim()
        return if (!custom.isNullOrEmpty()) custom else Build.MODEL
    }

    private fun buildDeviceDescriptionXml(): String {
        val name = xmlEscape(friendlyName())
        val mfr = xmlEscape(Build.MANUFACTURER)
        val model = xmlEscape(Build.MODEL)
        val uuid = deviceUuid()
        return """<?xml version="1.0" encoding="UTF-8"?>
<root xmlns="urn:schemas-upnp-org:device-1-0" xmlns:r="urn:restful-tv-org:schemas:upnp-dd">
  <specVersion>
    <major>1</major>
    <minor>0</minor>
  </specVersion>
  <device>
    <deviceType>$DIAL_DEVICE_TYPE</deviceType>
    <friendlyName>$name</friendlyName>
    <manufacturer>$mfr</manufacturer>
    <modelName>$model</modelName>
    <UDN>uuid:$uuid</UDN>
  </device>
</root>
"""
    }

    private fun buildAppStatusXml(
        appName: String,
        running: Boolean,
        additionalData: Map<String, String>,
    ): String {
        val sb = StringBuilder()
        sb.append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n")
        sb.append("<service xmlns=\"urn:dial-multiscreen-org:schemas:dial\" dialVer=\"2.1\">\n")
        sb.append("  <name>").append(xmlEscape(appName)).append("</name>\n")
        sb.append("  <options allowStop=\"true\"/>\n")
        sb.append("  <state>").append(if (running) "running" else "stopped").append("</state>\n")
        if (running) {
            sb.append("  <link rel=\"run\" href=\"run\"/>\n")
        }
        if (additionalData.isNotEmpty()) {
            sb.append("  <additionalData>\n")
            for ((k, v) in additionalData) {
                val tag = sanitizeXmlTag(k)
                if (tag.isNotEmpty()) {
                    sb.append("    <").append(tag).append(">")
                        .append(xmlEscape(v))
                        .append("</").append(tag).append(">\n")
                }
            }
            sb.append("  </additionalData>\n")
        }
        sb.append("</service>\n")
        return sb.toString()
    }

    private fun corsHeaders(origin: String?, includePreflight: Boolean = false): Map<String, String> {
        val map = linkedMapOf<String, String>()
        if (!origin.isNullOrBlank()) {
            map["Access-Control-Allow-Origin"] = origin
        }
        if (includePreflight) {
            map["Access-Control-Allow-Methods"] = "GET, POST, DELETE, OPTIONS"
            map["Access-Control-Allow-Headers"] = "Content-Type"
            map["Access-Control-Allow-Private-Network"] = "true"
            map["Access-Control-Max-Age"] = "86400"
        }
        return map
    }

    private fun sendResponse(
        sock: Socket,
        code: Int,
        reason: String,
        body: ByteArray,
        contentType: String?,
        extraHeaders: Map<String, String> = emptyMap(),
    ) {
        val sb = StringBuilder()
        sb.append("HTTP/1.1 ").append(code).append(' ').append(reason).append("\r\n")
        if (contentType != null) {
            sb.append("Content-Type: ").append(contentType).append("\r\n")
        }
        sb.append("Content-Length: ").append(body.size).append("\r\n")
        sb.append("Connection: close\r\n")
        for ((k, v) in extraHeaders) {
            sb.append(k).append(": ").append(v).append("\r\n")
        }
        sb.append("\r\n")
        val out = sock.getOutputStream()
        out.write(sb.toString().toByteArray(StandardCharsets.UTF_8))
        if (body.isNotEmpty()) {
            out.write(body)
        }
        out.flush()
    }

    private fun readHttpHeaderBlock(input: BufferedInputStream): String? {
        val out = ByteArrayOutputStream()
        var matched = 0
        while (out.size() < MAX_HEADER_BYTES) {
            val b = input.read()
            if (b == -1) break
            out.write(b)
            matched = when {
                (matched == 0 || matched == 2) && b == '\r'.code -> matched + 1
                (matched == 1 || matched == 3) && b == '\n'.code -> matched + 1
                b == '\r'.code -> 1
                else -> 0
            }
            if (matched == 4) {
                return out.toString(StandardCharsets.UTF_8.name()).trimEnd('\r', '\n')
            }
        }
        return null
    }

    private fun readExact(input: BufferedInputStream, length: Int): ByteArray {
        val buf = ByteArray(length)
        var off = 0
        while (off < length) {
            val n = input.read(buf, off, length - off)
            if (n <= 0) break
            off += n
        }
        return if (off == length) buf else buf.copyOf(off)
    }

    private fun readChunkedBody(input: BufferedInputStream, maxBytes: Int): ByteArray {
        val out = ByteArrayOutputStream()
        while (out.size() < maxBytes) {
            val sizeLine = readLineCrLf(input) ?: break
            val chunkSize = sizeLine.substringBefore(';').trim().toIntOrNull(16) ?: break
            if (chunkSize <= 0) break
            val toRead = minOf(chunkSize, maxBytes - out.size())
            val chunk = readExact(input, toRead)
            out.write(chunk)
            // Skip remaining bytes in chunk if capped, plus trailing CRLF
            var skip = chunkSize - toRead
            while (skip > 0) {
                val n = input.skip(skip.toLong())
                if (n <= 0) break
                skip -= n.toInt()
            }
            readLineCrLf(input)
        }
        return out.toByteArray()
    }

    private fun readLineCrLf(input: BufferedInputStream): String? {
        val out = ByteArrayOutputStream()
        while (out.size() < 256) {
            val b = input.read()
            if (b == -1) return if (out.size() > 0) out.toString(StandardCharsets.UTF_8.name()) else null
            if (b == '\n'.code) break
            if (b != '\r'.code) out.write(b)
        }
        return out.toString(StandardCharsets.UTF_8.name())
    }

    private fun parseHeaders(raw: String): Map<String, String> {
        val map = HashMap<String, String>()
        for (line in raw.split("\r\n")) {
            val idx = line.indexOf(':')
            if (idx > 0) {
                map[line.substring(0, idx).trim().lowercase(Locale.US)] = line.substring(idx + 1).trim()
            }
        }
        return map
    }

    private fun parseFormEncoded(body: String): Map<String, String> {
        val result = linkedMapOf<String, String>()
        if (body.isBlank()) return result
        for (pair in body.split('&')) {
            if (pair.isEmpty()) continue
            val eq = pair.indexOf('=')
            val rawK = if (eq >= 0) pair.substring(0, eq) else pair
            val rawV = if (eq >= 0) pair.substring(eq + 1) else ""
            val k = runCatching { URLDecoder.decode(rawK, "UTF-8") }.getOrDefault(rawK)
            val v = runCatching { URLDecoder.decode(rawV, "UTF-8") }.getOrDefault(rawV)
            if (k.isNotEmpty()) result[k] = v
        }
        return result
    }

    private fun sanitizeXmlTag(name: String): String {
        val cleaned = buildString {
            for (c in name) {
                if (c.isLetterOrDigit() || c == '_' || c == '-' || c == '.') append(c)
            }
        }
        return if (cleaned.isNotEmpty() && (cleaned[0].isLetter() || cleaned[0] == '_')) cleaned else ""
    }

    private fun xmlEscape(s: String): String = buildString(s.length) {
        for (c in s) {
            when (c) {
                '&' -> append("&amp;")
                '<' -> append("&lt;")
                '>' -> append("&gt;")
                '"' -> append("&quot;")
                '\'' -> append("&apos;")
                else -> append(c)
            }
        }
    }

    companion object {
        private const val TAG = "FranklinDialCast"
        private const val SSDP_ADDR = "239.255.255.250"
        private const val SSDP_PORT = 1900
        const val HTTP_PORT = 52235
        private const val DIAL_ST = "urn:dial-multiscreen-org:service:dial:1"
        private const val DIAL_DEVICE_TYPE = "urn:dial-multiscreen-org:device:dial:1"
        private const val CHANNEL_ID = "franklin_dial_cast"
        private const val NOTIFICATION_ID = 4102
        private const val MAX_HEADER_BYTES = 8192
        private const val MAX_BODY_BYTES = 16384
        private const val HTTP_WORKER_THREADS = 4
        private const val ACTION_STOP = "com.jio.franklin.settings.ACTION_STOP_DIAL"
        private const val PREF_SETTING_KEY = "franklin_dial_cast_enabled"

        fun isEnabled(context: Context): Boolean {
            return runCatching {
                Settings.Global.getInt(context.contentResolver, PREF_SETTING_KEY, 1) != 0
            }.getOrDefault(true)
        }

        fun setEnabled(context: Context, enabled: Boolean) {
            runCatching {
                Settings.Global.putInt(context.contentResolver, PREF_SETTING_KEY, if (enabled) 1 else 0)
            }
            if (enabled) {
                start(context)
            } else {
                stop(context)
            }
        }

        fun start(context: Context) {
            if (!isEnabled(context)) return
            runCatching {
                context.startForegroundService(Intent(context, DialCastService::class.java))
            }.onFailure {
                Log.w(TAG, "Failed to start DialCastService", it)
            }
        }

        fun stop(context: Context) {
            runCatching {
                context.stopService(Intent(context, DialCastService::class.java))
            }
        }
    }
}

class DialCastBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        if (action == Intent.ACTION_BOOT_COMPLETED || action == Intent.ACTION_LOCKED_BOOT_COMPLETED) {
            DialCastService.start(context.applicationContext)
        }
    }
}
