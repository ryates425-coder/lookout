import Foundation

/// Must match `PortableRandom.kt` on Android for cross‑platform piece order.
struct PortableRandom {
    private var state: UInt32

    init(seed: Int64) {
        state = UInt32(truncatingIfNeeded: seed) ^ 0xA341_316C
    }

    mutating func nextUInt() -> UInt32 {
        state &+= 0x9E37_79B9
        var z = state
        z = (z ^ (z >> 16)) &* 0x85EB_CA6B
        z = (z ^ (z >> 13)) &* 0xC2B2_AE35
        return z ^ (z >> 16)
    }

    mutating func nextInt(_ n: Int) -> Int {
        guard n > 0 else { return 0 }
        return Int(nextUInt() % UInt32(n))
    }
}
