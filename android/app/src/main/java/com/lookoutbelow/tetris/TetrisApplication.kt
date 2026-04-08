package com.lookoutbelow.tetris

import android.app.Application
import android.os.Handler
import android.os.Looper
import com.lookoutbelow.tetris.net.VersusLanSession

class TetrisApplication : Application() {
    /** Active LAN session while in a versus game or until closed. */
    @Volatile
    var lanSession: VersusLanSession? = null

    /**
     * Set by [com.lookoutbelow.tetris.ui.GameViewModel] for the active versus match; invoked on the main thread.
     * [ackMsgId] non-null: VM must [VersusLanSession.sendAck] / [VersusLanSession.sendNack] after engine applies.
     */
    @Volatile
    var versusPeerGarbageRowsHandler: ((Int, Long?) -> Unit)? = null

    @Volatile
    var versusPeerPauseHandler: ((Long?) -> Unit)? = null

    @Volatile
    var versusPeerResumeHandler: ((Long?) -> Unit)? = null

    @Volatile
    var versusPeerLeftHandler: ((Long?) -> Unit)? = null

    private val versusInboxLock = Any()
    private val versusInbox = ArrayDeque<VersusPeerNetEvent>()
    private val mainHandler = Handler(Looper.getMainLooper())
    private val versusFlushScheduleLock = Any()
    private var versusInboxFlushScheduled = false

    /**
     * Thread-safe. Pause/resume are inserted at the **front** so they are applied before buffered garbage.
     * Always schedules a main-thread drain; events are held until handlers are installed.
     */
    fun enqueueVersusPeerNetEvent(event: VersusPeerNetEvent) {
        if (event is VersusPeerNetEvent.GarbageRows && event.rows <= 0) return
        synchronized(versusInboxLock) {
            when (event) {
                is VersusPeerNetEvent.Pause,
                is VersusPeerNetEvent.Resume,
                is VersusPeerNetEvent.PeerLeft,
                -> versusInbox.addFirst(event)
                is VersusPeerNetEvent.GarbageRows -> versusInbox.addLast(event)
            }
        }
        scheduleVersusInboxFlush()
    }

    private fun scheduleVersusInboxFlush() {
        synchronized(versusFlushScheduleLock) {
            if (versusInboxFlushScheduled) return
            versusInboxFlushScheduled = true
        }
        mainHandler.post {
            synchronized(versusFlushScheduleLock) { versusInboxFlushScheduled = false }
            drainVersusInboxOnMain()
        }
    }

    /** Call from main after setting handlers so any peer messages that arrived first are applied. */
    fun flushVersusPeerInbox() {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            mainHandler.post { drainVersusInboxOnMain() }
            return
        }
        drainVersusInboxOnMain()
    }

    private fun drainVersusInboxOnMain() {
        while (true) {
            val event: VersusPeerNetEvent =
                synchronized(versusInboxLock) {
                    if (versusInbox.isEmpty()) return
                    versusInbox.removeFirst()
                }
            when (event) {
                is VersusPeerNetEvent.Pause -> {
                    val h = versusPeerPauseHandler
                    if (h != null) {
                        h.invoke(event.ackMsgId)
                    } else {
                        synchronized(versusInboxLock) { versusInbox.addFirst(event) }
                        return
                    }
                }
                is VersusPeerNetEvent.Resume -> {
                    val h = versusPeerResumeHandler
                    if (h != null) {
                        h.invoke(event.ackMsgId)
                    } else {
                        synchronized(versusInboxLock) { versusInbox.addFirst(event) }
                        return
                    }
                }
                is VersusPeerNetEvent.PeerLeft -> {
                    val h = versusPeerLeftHandler
                    if (h != null) {
                        h.invoke(event.ackMsgId)
                    } else {
                        synchronized(versusInboxLock) { versusInbox.addFirst(event) }
                        return
                    }
                }
                is VersusPeerNetEvent.GarbageRows -> {
                    val h = versusPeerGarbageRowsHandler
                    if (h != null) {
                        h.invoke(event.rows, event.ackMsgId)
                    } else {
                        synchronized(versusInboxLock) { versusInbox.addFirst(event) }
                        return
                    }
                }
            }
        }
    }

    fun clearVersusPeerInbox() {
        synchronized(versusInboxLock) { versusInbox.clear() }
    }
}
