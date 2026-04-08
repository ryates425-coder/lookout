package com.lookoutbelow.tetris.nakama

import java.nio.ByteBuffer
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.UUID

/** Prefix for Nakama `MatchCreate.name`; namespaces room keys on a shared cluster. */
const val LOOKOUT_NAKAMA_ROOM_KEY_PREFIX: String = "lookoutbelow:"

const val LOOKOUT_NAKAMA_ROOM_CODE_LEN: Int = 6

private val namespaceDns: UUID = UUID.fromString("6ba7b810-9dad-11d1-80b4-00c04fd430c8")

private const val ROOM_CODE_ALPHABET: String = "23456789ABCDEFGHJKLMNPQRSTUVWXYZ"

/** RFC 4122 UUID v5 (SHA-1), matching Nakama relay `matchCreate` when [name] is non-empty. */
internal fun uuidV5(namespace: UUID, name: String): UUID {
    val md = MessageDigest.getInstance("SHA-1")
    md.update(uuidToBytes(namespace))
    md.update(name.toByteArray(StandardCharsets.UTF_8))
    val hash = md.digest()
    hash[6] = ((hash[6].toInt() and 0x0f) or 0x50).toByte()
    hash[8] = ((hash[8].toInt() and 0x3f) or 0x80).toByte()
    val bb = ByteBuffer.wrap(hash, 0, 16)
    return UUID(bb.long, bb.long)
}

private fun uuidToBytes(uuid: UUID): ByteArray =
    ByteBuffer.allocate(16).apply {
        putLong(uuid.mostSignificantBits)
        putLong(uuid.leastSignificantBits)
    }.array()

internal fun lookoutNakamaRoomKeyFromCode(normalizedCode: String): String =
    LOOKOUT_NAKAMA_ROOM_KEY_PREFIX + normalizedCode

fun normalizeLookoutNakamaRoomInput(raw: String): String =
    raw.uppercase().filter { it.isLetterOrDigit() }

fun generateLookoutNakamaRoomCode(rnd: SecureRandom = SecureRandom()): String =
    buildString(LOOKOUT_NAKAMA_ROOM_CODE_LEN) {
        repeat(LOOKOUT_NAKAMA_ROOM_CODE_LEN) {
            append(ROOM_CODE_ALPHABET[rnd.nextInt(ROOM_CODE_ALPHABET.length)])
        }
    }

fun nakamaRelayMatchIdFromLookoutRoomKey(roomKey: String): String =
    uuidV5(namespaceDns, roomKey).toString() + "."

fun resolveLookoutNakamaJoinMatchId(input: String): String? {
    val t = input.trim()
    if (t.isEmpty()) return null

    val hasTrailingDot = t.endsWith('.')
    val core = if (hasTrailingDot) t.dropLast(1).trim() else t

    val looksLikeUuid =
        core.length == 36 &&
            core[8] == '-' &&
            core[13] == '-' &&
            core[18] == '-' &&
            core[23] == '-' &&
            core.all { it == '-' || it.isDigit() || it in 'a'..'f' || it in 'A'..'F' }

    if (looksLikeUuid) {
        val u = runCatching { UUID.fromString(core) }.getOrNull() ?: return null
        return u.toString() + "."
    }

    val code = normalizeLookoutNakamaRoomInput(t)
    if (code.length != LOOKOUT_NAKAMA_ROOM_CODE_LEN) return null
    val roomKey = lookoutNakamaRoomKeyFromCode(code)
    return nakamaRelayMatchIdFromLookoutRoomKey(roomKey)
}
