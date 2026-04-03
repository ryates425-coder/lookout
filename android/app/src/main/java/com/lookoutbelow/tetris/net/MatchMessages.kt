package com.lookoutbelow.tetris.net

import org.json.JSONObject

object MatchMessages {
    fun matchJson(seed: Long): String =
        JSONObject()
            .put("type", "match")
            .put("seed", seed)
            .toString()

    fun eliminatedJson(score: Int, lines: Int): String =
        JSONObject()
            .put("type", "eliminated")
            .put("score", score)
            .put("lines", lines)
            .toString()

    fun parseSeed(line: String): Long? =
        try {
            val o = JSONObject(line)
            if (o.optString("type") == "match") o.getLong("seed") else null
        } catch (_: Exception) {
            null
        }

    fun isEliminated(line: String): Boolean =
        try {
            JSONObject(line).optString("type") == "eliminated"
        } catch (_: Exception) {
            false
        }
}
