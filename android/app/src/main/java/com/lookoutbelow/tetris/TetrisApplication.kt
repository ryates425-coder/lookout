package com.lookoutbelow.tetris

import android.app.Application
import com.lookoutbelow.tetris.net.LanMatchSession

class TetrisApplication : Application() {
    /** Active LAN session while in a versus game or until closed. */
    @Volatile
    var lanSession: LanMatchSession? = null
}
