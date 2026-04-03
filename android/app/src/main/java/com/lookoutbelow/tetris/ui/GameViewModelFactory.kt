package com.lookoutbelow.tetris.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import com.lookoutbelow.tetris.TetrisApplication

class GameViewModelFactory(
    private val application: TetrisApplication,
    private val isSinglePlayer: Boolean,
    private val matchSeed: Long,
) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        if (modelClass.isAssignableFrom(GameViewModel::class.java)) {
            return GameViewModel(application, isSinglePlayer, matchSeed) as T
        }
        throw IllegalArgumentException("Unknown ViewModel class")
    }
}
