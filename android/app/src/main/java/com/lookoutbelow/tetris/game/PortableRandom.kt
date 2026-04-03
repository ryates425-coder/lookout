package com.lookoutbelow.tetris.game

/**
 * Small deterministic PRNG — must match [ios/Shared/PortableRandom.swift] byte-for-byte in behavior
 * so LAN matches see the same piece order on both platforms.
 */
class PortableRandom(seed: Long) {
    private var state: UInt = seed.toUInt() xor 0xA341_316Cu

    fun nextUInt(): UInt {
        state += 0x9E37_79B9u
        var z = state
        z = (z xor (z shr 16)) * 0x85EB_CA6Bu
        z = (z xor (z shr 13)) * 0xC2B2_AE35u
        return z xor (z shr 16)
    }

    fun nextInt(n: Int): Int {
        if (n <= 0) return 0
        return (nextUInt() % n.toUInt()).toInt()
    }
}
