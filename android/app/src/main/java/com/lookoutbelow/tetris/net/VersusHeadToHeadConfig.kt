package com.lookoutbelow.tetris.net

/** Head-to-head: Locx-style single HTTP port + mDNS (see [HttpLanMatchSession]). */
object VersusHeadToHeadConfig {
    const val LAN_HTTP_PORT: Int = 28_765
    const val NSD_SERVICE_TYPE: String = "_lookoutbelow-h2h._tcp."

    internal const val HTTP_TOKEN_HEADER: String = "X-LookOut-Below-Token"
    internal const val MDNS_TXT_DISPLAY_NAME: String = "dn"
}
