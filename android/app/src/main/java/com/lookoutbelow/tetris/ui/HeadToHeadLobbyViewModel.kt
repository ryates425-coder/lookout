package com.lookoutbelow.tetris.ui



import android.app.Application

import android.content.Context

import android.net.ConnectivityManager

import android.net.nsd.NsdManager

import android.net.nsd.NsdServiceInfo

import android.os.Build

import android.os.Handler

import android.os.Looper

import androidx.lifecycle.AndroidViewModel

import androidx.lifecycle.viewModelScope

import com.lookoutbelow.tetris.BuildConfig

import com.lookoutbelow.tetris.TetrisApplication

import com.lookoutbelow.tetris.VersusPeerNetEvent

import com.lookoutbelow.tetris.data.HeadToHeadLobbyStore

import com.lookoutbelow.tetris.nakama.lookoutNakamaDeviceId

import com.lookoutbelow.tetris.net.HttpLanMatchSession

import com.lookoutbelow.tetris.net.NakamaVersusSession

import com.lookoutbelow.tetris.net.NetUtil

import com.lookoutbelow.tetris.net.VersusHeadToHeadConfig

import java.net.Inet4Address

import java.net.Inet6Address

import java.net.InetAddress

import java.util.concurrent.ConcurrentHashMap

import java.util.concurrent.Executor

import kotlinx.coroutines.Job

import kotlinx.coroutines.delay

import kotlinx.coroutines.flow.MutableStateFlow

import kotlinx.coroutines.flow.StateFlow

import kotlinx.coroutines.flow.asStateFlow

import kotlinx.coroutines.launch



data class H2HPeer(

    val serviceName: String,

    /** Locx-style `http://host:port` (no trailing slash). */

    val baseUrl: String,

    val displayLabel: String,

)



private object H2hNsdNames {

    fun localServiceName(instanceId: String, displayName: String): String {

        val hex4 = instanceId.replace("-", "").takeLast(4).lowercase()

        val n =

            displayName.trim().ifBlank { "Player" }

                .replace(Regex("[^a-zA-Z0-9]"), "")

                .take(20)

                .ifBlank { "Player" }

        return "h2h-$hex4-$n".take(63)

    }



    fun parseDisplayLabel(serviceName: String): String {

        val m = Regex("^h2h-[a-f0-9]{4}-(.+)$").find(serviceName) ?: return serviceName

        return m.groupValues.getOrElse(1) { serviceName }.ifBlank { serviceName }

    }

}



class HeadToHeadLobbyViewModel(

    application: Application,

    private val onNavigateVersus: (Long) -> Unit,

) : AndroidViewModel(application) {

    private val app = application as TetrisApplication

    private val store = HeadToHeadLobbyStore(application)

    private val mainHandler = Handler(Looper.getMainLooper())

    private val mainExecutor = Executor { mainHandler.post(it) }

    private val nsdManager = application.applicationContext.getSystemService(Context.NSD_SERVICE) as NsdManager

    private val cm = app.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager



    private val activeServiceInfoCallbacks = ConcurrentHashMap.newKeySet<NsdManager.ServiceInfoCallback>()



    private var localInstanceId: String = ""

    @Volatile

    private var localRegisteredServiceName: String? = null



    /** HTTP host for this lobby screen ([HttpLanMatchSession]); same instance becomes [TetrisApplication.lanSession] until join as client. */

    private var hostingSession: HttpLanMatchSession? = null

    private var nakamaVersusSession: NakamaVersusSession? = null

    private val _nakamaRoomCode = MutableStateFlow<String?>(null)

    val nakamaRoomCode: StateFlow<String?> = _nakamaRoomCode.asStateFlow()

    private val _onlineHostBusy = MutableStateFlow(false)

    val onlineHostBusy: StateFlow<Boolean> = _onlineHostBusy.asStateFlow()



    private val peersMap = ConcurrentHashMap<String, H2HPeer>()

    private val _peers = MutableStateFlow<List<H2HPeer>>(emptyList())

    val peers: StateFlow<List<H2HPeer>> = _peers.asStateFlow()



    private val _displayNameField = MutableStateFlow("")

    val displayNameField: StateFlow<String> = _displayNameField.asStateFlow()



    private val _status = MutableStateFlow("")

    val status: StateFlow<String> = _status.asStateFlow()



    private val _error = MutableStateFlow<String?>(null)

    val error: StateFlow<String?> = _error.asStateFlow()



    private val _outgoingBusy = MutableStateFlow(false)

    val outgoingBusy: StateFlow<Boolean> = _outgoingBusy.asStateFlow()



    @Volatile

    private var discoveryStarted = false

    @Volatile

    private var registrationActive = false

    @Volatile

    private var pendingReregister = false



    private var debounceSave: Job? = null



    private val resolveListener =

        object : NsdManager.ResolveListener {

            override fun onResolveFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {}



            @Suppress("DEPRECATION")

            override fun onServiceResolved(serviceInfo: NsdServiceInfo) {

                applyResolvedServiceInfo(serviceInfo)

            }

        }



    private fun preferredHost(info: NsdServiceInfo): InetAddress? {

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {

            val addrs = info.hostAddresses

            if (addrs.isNotEmpty()) {

                return addrs.firstOrNull { it is Inet4Address } ?: addrs.firstOrNull()

            }

        }

        @Suppress("DEPRECATION")

        return info.host

    }



    private fun hostToHttpAuthority(host: InetAddress): String? {

        return when (host) {

            is Inet6Address -> {

                val raw = host.hostAddress ?: return null

                "[$raw]"

            }

            else -> host.hostAddress

        }

    }



    private fun applyResolvedServiceInfo(serviceInfo: NsdServiceInfo) {

        val host = preferredHost(serviceInfo) ?: return

        val port = serviceInfo.port

        val name = serviceInfo.serviceName ?: return

        if (port <= 0) return

        val authority = hostToHttpAuthority(host) ?: return

        val selfName = localRegisteredServiceName

        if (selfName != null && name == selfName) return

        val mySuffix = localInstanceId.replace("-", "").takeLast(4).lowercase()

        if (mySuffix.isNotEmpty() && name.startsWith("h2h-$mySuffix-")) return

        val label = H2hNsdNames.parseDisplayLabel(name)

        val baseUrl = "http://$authority:$port"

        peersMap[name] =

            H2HPeer(

                serviceName = name,

                baseUrl = baseUrl,

                displayLabel = label,

            )

        flushPeers()

    }



    private fun unregisterServiceInfoCallbackSafe(cb: NsdManager.ServiceInfoCallback) {

        if (!activeServiceInfoCallbacks.remove(cb)) return

        try {

            nsdManager.unregisterServiceInfoCallback(cb)

        } catch (_: Exception) {

        }

    }



    private fun resolveDiscoveredService(serviceInfo: NsdServiceInfo) {

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {

            val callback =

                object : NsdManager.ServiceInfoCallback {

                    override fun onServiceInfoCallbackRegistrationFailed(errorCode: Int) {

                        unregisterServiceInfoCallbackSafe(this)

                    }



                    override fun onServiceUpdated(info: NsdServiceInfo) {

                        val h = preferredHost(info)

                        if (h != null && info.port > 0) {

                            applyResolvedServiceInfo(info)

                            unregisterServiceInfoCallbackSafe(this)

                        }

                    }



                    override fun onServiceLost() {

                        unregisterServiceInfoCallbackSafe(this)

                    }



                    override fun onServiceInfoCallbackUnregistered() {}

                }

            activeServiceInfoCallbacks.add(callback)

            try {

                nsdManager.registerServiceInfoCallback(serviceInfo, mainExecutor, callback)

            } catch (_: Exception) {

                activeServiceInfoCallbacks.remove(callback)

            }

        } else {

            @Suppress("DEPRECATION")

            nsdManager.resolveService(serviceInfo, resolveListener)

        }

    }



    private val discoveryListener =

        object : NsdManager.DiscoveryListener {

            override fun onDiscoveryStarted(serviceType: String) {}



            override fun onDiscoveryStopped(serviceType: String) {}



            override fun onServiceFound(serviceInfo: NsdServiceInfo) {

                if (serviceInfo.serviceType?.contains("lookoutbelow-h2h") != true) return

                try {

                    resolveDiscoveredService(serviceInfo)

                } catch (_: Exception) {

                }

            }



            override fun onServiceLost(serviceInfo: NsdServiceInfo) {

                val n = serviceInfo.serviceName ?: return

                peersMap.remove(n)

                flushPeers()

            }



            override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {

                mainHandler.post { _error.value = "Discovery failed ($errorCode)." }

            }



            override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) {}

        }



    private val registrationListener =

        object : NsdManager.RegistrationListener {

            override fun onServiceRegistered(serviceInfo: NsdServiceInfo) {

                localRegisteredServiceName = serviceInfo.serviceName

                registrationActive = true

            }



            override fun onRegistrationFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {

                registrationActive = false

                mainHandler.post {

                    _error.value = "Could not advertise on LAN ($errorCode)."

                }

            }



            override fun onServiceUnregistered(serviceInfo: NsdServiceInfo) {

                registrationActive = false

                localRegisteredServiceName = null

                if (pendingReregister && hostingSession != null) {

                    pendingReregister = false

                    mainHandler.post { registerAdvertisement() }

                } else {

                    pendingReregister = false

                }

            }



            override fun onUnregistrationFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {}

        }



    fun onScreenVisible(instanceId: String, initialDisplayName: String) {

        localInstanceId = instanceId

        _displayNameField.value = initialDisplayName

        _error.value = null

        _status.value = ""

        VersusSignals.reset()

        app.lanSession?.close()

        app.lanSession = null

    }



    /**
     * Composable left the composition (e.g. navigated to versus). Stop mDNS only; keep
     * [hostingSession] / [nakamaVersusSession] alive as [TetrisApplication.lanSession] for gameplay.
     */
    fun onLobbyComposableDisposed() {

        stopLobbyMdnsOnly()

        debounceSave?.cancel()

        debounceSave = null

    }

    /** User pressed Back from the lobby (not entering a match). Tear down local host + Nakama waiting room. */
    fun onExitLobbyViaBack() {

        stopLobbyMdnsOnly()

        debounceSave?.cancel()

        debounceSave = null

        nakamaVersusSession?.let { s ->

            s.close()

            if (app.lanSession === s) {

                app.lanSession = null

            }

        }

        nakamaVersusSession = null

        _nakamaRoomCode.value = null

        _onlineHostBusy.value = false

        hostingSession?.let { h ->

            h.close()

            if (app.lanSession === h) {

                app.lanSession = null

            }

        }

        hostingSession = null

    }



    fun onDisplayNameChange(value: String) {

        _displayNameField.value = value

        debounceSave?.cancel()

        debounceSave =

            viewModelScope.launch {

                delay(550)

                store.setDisplayName(_displayNameField.value)

            }

    }



    private fun requestAdvertisementRestart() {

        if (!registrationActive) {

            registerAdvertisement()

            return

        }

        pendingReregister = true

        try {

            nsdManager.unregisterService(registrationListener)

        } catch (_: Exception) {

            pendingReregister = false

            registerAdvertisement()

        }

    }



    fun challenge(peer: H2HPeer) {

        if (_outgoingBusy.value) return

        val name = _displayNameField.value.trim()

        if (name.isEmpty()) {

            _error.value = "Enter a screen name first."

            return

        }

        val joinHost =

            try {

                InetAddress.getByName(

                    java.net.URI(peer.baseUrl).host ?: return,

                )

            } catch (_: Exception) {

                _error.value = "Invalid host URL."

                return

            }

        val joinNet = NetUtil.preferredLanNetwork(cm, joinHost as? Inet4Address)



        _outgoingBusy.value = true

        _error.value = null

        _status.value = "Connecting…"

        VersusSignals.reset()

        stopLobbyMdnsOnly()

        val prevHost = hostingSession

        hostingSession = null

        prevHost?.close()

        if (app.lanSession === prevHost) {

            app.lanSession = null

        }



        val holder = arrayOfNulls<HttpLanMatchSession>(1)

        val session =

            HttpLanMatchSession(

                onMatchSeed = { seed ->

                    mainHandler.post {

                        app.lanSession = holder[0]

                        _outgoingBusy.value = false

                        onNavigateVersus(seed)

                    }

                },

                onPeerEliminated = { VersusSignals.peerEliminated() },

                onPeerGarbageRows = { rows, msgId ->

                    app.enqueueVersusPeerNetEvent(VersusPeerNetEvent.GarbageRows(rows, msgId))

                },

                onPeerVersusPause = { msgId ->

                    app.enqueueVersusPeerNetEvent(VersusPeerNetEvent.Pause(msgId))

                },

                onPeerVersusResume = { msgId ->

                    app.enqueueVersusPeerNetEvent(VersusPeerNetEvent.Resume(msgId))

                },

                onPeerLeftGame = { msgId ->
                    app.enqueueVersusPeerNetEvent(VersusPeerNetEvent.PeerLeft(msgId))
                },

                onDisconnected = { VersusSignals.peerConnectionLost() },

                onError = { msg ->

                    mainHandler.post {

                        _error.value = msg

                        holder[0]?.close()

                        if (app.lanSession === holder[0]) {

                            app.lanSession = null

                        }

                        _outgoingBusy.value = false

                        _status.value = "Hosting and looking for players on this Wi‑Fi…"

                        startNetworking()

                    }

                },

                onHostListening = null,

                connectivityManager = cm,

                bindNetwork = joinNet,

            )

        holder[0] = session

        app.lanSession = session

        session.connectClient(name, peer.baseUrl)

    }



    private fun startNetworking() {

        stopLobbyMdnsOnly()

        peersMap.clear()

        flushPeers()

        VersusSignals.reset()

        nakamaVersusSession?.close()

        nakamaVersusSession = null

        _nakamaRoomCode.value = null

        app.lanSession?.close()

        app.lanSession = null



        val primary = NetUtil.primaryLanIPv4().takeIf { it != "?" && it.isNotBlank() }

        val hostInet =

            primary?.let {

                runCatching { InetAddress.getByName(it) as? Inet4Address }.getOrNull()

            }

        val hostNet =

            hostInet?.let { NetUtil.networkOwningIpv4(cm, it) }

                ?: NetUtil.preferredLanNetwork(cm, null)



        val holder = arrayOfNulls<HttpLanMatchSession>(1)

        val session =

            HttpLanMatchSession(

                onMatchSeed = { seed ->

                    mainHandler.post {

                        stopLobbyMdnsOnly()

                        app.lanSession = holder[0]

                        onNavigateVersus(seed)

                    }

                },

                onPeerEliminated = { VersusSignals.peerEliminated() },

                onPeerGarbageRows = { rows, msgId ->

                    app.enqueueVersusPeerNetEvent(VersusPeerNetEvent.GarbageRows(rows, msgId))

                },

                onPeerVersusPause = { msgId ->

                    app.enqueueVersusPeerNetEvent(VersusPeerNetEvent.Pause(msgId))

                },

                onPeerVersusResume = { msgId ->

                    app.enqueueVersusPeerNetEvent(VersusPeerNetEvent.Resume(msgId))

                },

                onPeerLeftGame = { msgId ->
                    app.enqueueVersusPeerNetEvent(VersusPeerNetEvent.PeerLeft(msgId))
                },

                onDisconnected = { VersusSignals.peerConnectionLost() },

                onError = { msg ->

                    mainHandler.post {

                        _error.value = msg

                    }

                },

                onHostListening = null,

                connectivityManager = cm,

                bindNetwork = hostNet,

            )

        session.advertisedHostDisplayName = _displayNameField.value.trim().ifBlank { "Player" }

        holder[0] = session

        if (!session.beginHosting()) {

            _error.value = "Could not start LAN match host (port ${VersusHeadToHeadConfig.LAN_HTTP_PORT})."

            return

        }

        hostingSession = session

        app.lanSession = session

        registerAdvertisement()

        startDiscovery()

    }



    private fun registerAdvertisement() {

        if (localInstanceId.isEmpty()) return

        val svcName = H2hNsdNames.localServiceName(localInstanceId, _displayNameField.value)

        val info =

            NsdServiceInfo().apply {

                serviceType = VersusHeadToHeadConfig.NSD_SERVICE_TYPE

                serviceName = svcName

                port = VersusHeadToHeadConfig.LAN_HTTP_PORT

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {

                    val dn = _displayNameField.value.trim().ifBlank { "Player" }.take(200)

                    runCatching {

                        setAttribute(VersusHeadToHeadConfig.MDNS_TXT_DISPLAY_NAME, dn)

                    }

                }

            }

        try {

            nsdManager.registerService(info, NsdManager.PROTOCOL_DNS_SD, registrationListener)

        } catch (e: Exception) {

            _error.value = e.message ?: "NSD register failed"

        }

    }



    private fun startDiscovery() {

        if (discoveryStarted) return

        try {

            nsdManager.discoverServices(

                VersusHeadToHeadConfig.NSD_SERVICE_TYPE,

                NsdManager.PROTOCOL_DNS_SD,

                discoveryListener,

            )

            discoveryStarted = true

        } catch (e: Exception) {

            _error.value = e.message ?: "Discovery start failed"

        }

    }



    /** Stops mDNS publish + browse only; keeps [HttpLanMatchSession] alive for gameplay. */

    private fun stopLobbyMdnsOnly() {

        for (cb in activeServiceInfoCallbacks.toMutableSet()) {

            unregisterServiceInfoCallbackSafe(cb)

        }

        activeServiceInfoCallbacks.clear()

        if (discoveryStarted) {

            try {

                nsdManager.stopServiceDiscovery(discoveryListener)

            } catch (_: Exception) {

            }

            discoveryStarted = false

        }

        if (registrationActive || localRegisteredServiceName != null) {

            try {

                nsdManager.unregisterService(registrationListener)

            } catch (_: Exception) {

            }

        }

        registrationActive = false

        pendingReregister = false

        localRegisteredServiceName = null

        peersMap.clear()

        flushPeers()

    }



    private fun flushPeers() {

        val list = peersMap.values.sortedBy { it.displayLabel.lowercase() }

        mainHandler.post { _peers.value = list }

    }

    private fun cancelOnlineNakama() {

        val s = nakamaVersusSession ?: return

        s.close()

        if (app.lanSession === s) {

            app.lanSession = null

        }

        nakamaVersusSession = null

        _nakamaRoomCode.value = null

        _onlineHostBusy.value = false

    }

    /** Switching to the Online tab: tear down LAN HTTP host and mDNS (same Wi‑Fi path). */

    fun onOnlineTabSelected() {

        stopLobbyMdnsOnly()

        val h = hostingSession

        hostingSession = null

        h?.close()

        if (app.lanSession === h) {

            app.lanSession = null

        }

        _status.value = ""

    }

    private fun buildNakamaSession(holder: Array<NakamaVersusSession?>): NakamaVersusSession {

        val ctx = getApplication<Application>().applicationContext

        return NakamaVersusSession(

            serverKey = BuildConfig.NAKAMA_SERVER_KEY,

            hostRaw = BuildConfig.NAKAMA_HOST,

            port = BuildConfig.NAKAMA_PORT,

            useSsl = BuildConfig.NAKAMA_USE_SSL,

            deviceId = ctx.lookoutNakamaDeviceId(),

            onMatchSeed = { seed ->

                mainHandler.post {

                    app.lanSession = holder[0]

                    _outgoingBusy.value = false

                    _onlineHostBusy.value = false

                    onNavigateVersus(seed)

                }

            },

            onPeerEliminated = { VersusSignals.peerEliminated() },

            onPeerGarbageRows = { rows, msgId ->

                app.enqueueVersusPeerNetEvent(VersusPeerNetEvent.GarbageRows(rows, msgId))

            },

            onPeerVersusPause = { msgId ->

                app.enqueueVersusPeerNetEvent(VersusPeerNetEvent.Pause(msgId))

            },

            onPeerVersusResume = { msgId ->

                app.enqueueVersusPeerNetEvent(VersusPeerNetEvent.Resume(msgId))

            },

            onPeerLeftGame = { msgId ->

                app.enqueueVersusPeerNetEvent(VersusPeerNetEvent.PeerLeft(msgId))

            },

            onDisconnected = { VersusSignals.peerConnectionLost() },

            onError = { msg ->

                mainHandler.post {

                    _error.value = msg

                    val s = holder[0]

                    s?.close()

                    if (app.lanSession === s) {

                        app.lanSession = null

                    }

                    if (nakamaVersusSession === s) {

                        nakamaVersusSession = null

                    }

                    _outgoingBusy.value = false

                    _onlineHostBusy.value = false

                }

            },

        )

    }

    fun beginOnlineNakamaHost() {

        if (_onlineHostBusy.value) return

        val name = _displayNameField.value.trim()

        if (name.isEmpty()) {

            _error.value = "Enter a screen name first."

            return

        }

        _error.value = null

        onOnlineTabSelected()

        cancelOnlineNakama()

        _onlineHostBusy.value = true

        VersusSignals.reset()

        val holder = arrayOfNulls<NakamaVersusSession>(1)

        val session = buildNakamaSession(holder)

        holder[0] = session

        nakamaVersusSession = session

        app.lanSession = session

        val seed = System.currentTimeMillis() xor System.nanoTime()

        session.startHosting(name, seed) { code ->

            mainHandler.post {

                _nakamaRoomCode.value = code

                _onlineHostBusy.value = false

            }

        }

    }

    fun joinOnlineNakama(roomCode: String) {

        if (_outgoingBusy.value) return

        val name = _displayNameField.value.trim()

        if (name.isEmpty()) {

            _error.value = "Enter a screen name first."

            return

        }

        val trimmedCode = roomCode.trim()

        if (trimmedCode.isEmpty()) {

            _error.value = "Enter a room code."

            return

        }

        _error.value = null

        _outgoingBusy.value = true

        onOnlineTabSelected()

        cancelOnlineNakama()

        VersusSignals.reset()

        val holder = arrayOfNulls<NakamaVersusSession>(1)

        val session = buildNakamaSession(holder)

        holder[0] = session

        nakamaVersusSession = session

        app.lanSession = session

        session.connectJoiner(name, trimmedCode)

    }



    override fun onCleared() {

        onExitLobbyViaBack()

        super.onCleared()

    }

}


