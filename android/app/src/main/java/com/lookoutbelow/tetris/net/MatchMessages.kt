package com.lookoutbelow.tetris.net

import com.lookoutbelow.tetris.VersusNackReason
import org.json.JSONObject

object MatchMessages {
    const val PROTO_V2 = 2
    const val TYPE_LAN_CAP = "lanCap"

    fun matchJson(seed: Long, proto: Int = PROTO_V2): String =
        JSONObject()
            .put("type", "match")
            .put("seed", seed)
            .put("proto", proto)
            .toString()

    fun eliminatedJson(score: Int, lines: Int): String =
        JSONObject()
            .put("type", "eliminated")
            .put("score", score)
            .put("lines", lines)
            .toString()

    /** Legacy leftGame (no ack). Prefer [leftGameJson]. */
    fun leftGameJson(): String =
        JSONObject()
            .put("type", "leftGame")
            .toString()

    fun leftGameJson(msgId: Long): String =
        JSONObject()
            .put("type", "leftGame")
            .put("msgId", msgId)
            .toString()

    fun lanCapJson(proto: Int = PROTO_V2): String =
        JSONObject()
            .put("type", TYPE_LAN_CAP)
            .put("proto", proto)
            .toString()

    fun ackJson(msgId: Long): String =
        JSONObject()
            .put("type", "ack")
            .put("msgId", msgId)
            .toString()

    fun nackJson(msgId: Long, reason: String): String =
        JSONObject()
            .put("type", "nack")
            .put("msgId", msgId)
            .put("reason", reason)
            .toString()

    /** Legacy (proto 1): no msgId. */
    fun garbageRowsJsonLegacy(rows: Int): String =
        JSONObject()
            .put("type", "garbage")
            .put("rows", rows)
            .toString()

    /** Reliable: includes msgId. */
    fun garbageRowsJson(rows: Int, msgId: Long): String =
        JSONObject()
            .put("type", "garbage")
            .put("rows", rows)
            .put("msgId", msgId)
            .toString()

    fun versusPauseJsonLegacy(): String =
        JSONObject().put("type", "versusPause").toString()

    fun versusPauseJson(msgId: Long): String =
        JSONObject()
            .put("type", "versusPause")
            .put("msgId", msgId)
            .toString()

    fun versusResumeJsonLegacy(): String =
        JSONObject().put("type", "versusResume").toString()

    fun versusResumeJson(msgId: Long): String =
        JSONObject()
            .put("type", "versusResume")
            .put("msgId", msgId)
            .toString()

    /** Keepalive so middleboxes don't drop idle TCP during a long match. */
    fun pingJson(): String = JSONObject().put("type", "ping").toString()

    fun isPing(line: String): Boolean =
        try {
            JSONObject(line).optString("type") == "ping"
        } catch (_: Exception) {
            false
        }

    /** Returns [Pair] of seed to proto (defaults to 1 if missing). */
    fun parseMatch(line: String): Pair<Long, Int>? {
        return try {
            val o = JSONObject(line)
            if (o.optString("type") != "match") {
                null
            } else {
                val seed = o.getLong("seed")
                val proto = if (o.has("proto")) o.getInt("proto") else 1
                seed to proto
            }
        } catch (_: Exception) {
            null
        }
    }

    /** @return proto value if this is a lanCap line, else null */
    fun parseLanCap(line: String): Int? {
        return try {
            val o = JSONObject(line)
            when {
                o.optString("type") != TYPE_LAN_CAP -> null
                o.has("proto") -> o.getInt("proto")
                else -> PROTO_V2
            }
        } catch (_: Exception) {
            null
        }
    }

    fun parseAck(line: String): Long? {
        return try {
            val o = JSONObject(line)
            if (o.optString("type") != "ack") {
                null
            } else {
                o.getLong("msgId")
            }
        } catch (_: Exception) {
            null
        }
    }

    fun parseNack(line: String): Pair<Long, String>? {
        return try {
            val o = JSONObject(line)
            if (o.optString("type") != "nack") {
                null
            } else {
                o.getLong("msgId") to o.optString("reason", VersusNackReason.BAD_PAYLOAD)
            }
        } catch (_: Exception) {
            null
        }
    }

    /** @return rows to optional msgId; msgId null means legacy line */
    fun parseGarbageLine(line: String): Pair<Int, Long?>? {
        return try {
            val o = JSONObject(line)
            if (o.optString("type") != "garbage") {
                null
            } else {
                val n = o.getInt("rows")
                if (n <= 0) {
                    null
                } else {
                    val mid = if (o.has("msgId")) o.getLong("msgId") else null
                    n to mid
                }
            }
        } catch (_: Exception) {
            null
        }
    }

    /** True if type is versusPause (legacy or reliable). */
    fun isVersusPauseType(line: String): Boolean =
        try {
            JSONObject(line).optString("type") == "versusPause"
        } catch (_: Exception) {
            false
        }

    fun isVersusResumeType(line: String): Boolean =
        try {
            JSONObject(line).optString("type") == "versusResume"
        } catch (_: Exception) {
            false
        }

    fun isEliminated(line: String): Boolean =
        try {
            JSONObject(line).optString("type") == "eliminated"
        } catch (_: Exception) {
            false
        }

    fun isLeftGame(line: String): Boolean =
        try {
            JSONObject(line).optString("type") == "leftGame"
        } catch (_: Exception) {
            false
        }
}
