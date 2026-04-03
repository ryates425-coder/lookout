import Foundation

final class BagRandomizer {
    private var random: PortableRandom
    private var bag: [TetrominoType] = []
    private var index = 7

    init(seed: Int64) {
        random = PortableRandom(seed: seed)
    }

    func next() -> TetrominoType {
        if index >= 7 {
            bag = Array(TetrominoType.allCases)
            for i in stride(from: 6, through: 1, by: -1) {
                let j = random.nextInt(i + 1)
                bag.swapAt(i, j)
            }
            index = 0
        }
        let piece = bag[index]
        index += 1
        return piece
    }
}
