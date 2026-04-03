package com.lookoutbelow.tetris.game

/** 7-bag randomizer with a fixed seed so two clients get the same sequence. */
class BagRandomizer(seed: Long) {
    private val random = PortableRandom(seed)
    private val bag = ArrayList<TetrominoType>(7)
    private var index = 7

    fun next(): TetrominoType {
        if (index >= 7) {
            bag.clear()
            bag.addAll(TetrominoType.all())
            shuffleBag()
            index = 0
        }
        return bag[index++]
    }

    private fun shuffleBag() {
        for (i in bag.size - 1 downTo 1) {
            val j = random.nextInt(i + 1)
            val tmp = bag[i]
            bag[i] = bag[j]
            bag[j] = tmp
        }
    }
}
