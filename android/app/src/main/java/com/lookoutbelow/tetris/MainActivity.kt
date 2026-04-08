package com.lookoutbelow.tetris

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.lookoutbelow.tetris.ui.GameScreen
import com.lookoutbelow.tetris.ui.GameViewModel
import com.lookoutbelow.tetris.ui.GameViewModelFactory
import com.lookoutbelow.tetris.ui.HeadToHeadLobbyScreen
import com.lookoutbelow.tetris.ui.LandingScreen
import com.lookoutbelow.tetris.ui.SettingsScreen
import com.lookoutbelow.tetris.ui.theme.LookOutTetrisTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            LookOutTetrisTheme {
                val nav = rememberNavController()
                NavHost(navController = nav, startDestination = "landing") {
                    composable("landing") {
                        LandingScreen(nav = nav)
                    }
                    composable("settings") {
                        SettingsScreen(nav = nav)
                    }
                    composable("headtohead") {
                        HeadToHeadLobbyScreen(nav = nav)
                    }
                    composable(
                        route = "game/single?startLevel={startLevel}",
                        arguments =
                            listOf(
                                navArgument("startLevel") {
                                    type = NavType.IntType
                                    defaultValue = 1
                                },
                            ),
                    ) { entry ->
                        val app = LocalContext.current.applicationContext as TetrisApplication
                        val seed = remember { System.currentTimeMillis() xor System.nanoTime() }
                        val startLevel = entry.arguments!!.getInt("startLevel").coerceAtLeast(1)
                        val factory = remember(seed, startLevel) {
                            GameViewModelFactory(app, true, seed, startLevel)
                        }
                        val vm: GameViewModel =
                            viewModel(
                                key = "single-$seed-$startLevel",
                                factory = factory,
                            )
                        GameScreen(nav = nav, vm = vm)
                    }
                    composable(
                        route = "game/versus/{seed}",
                        arguments =
                            listOf(
                                navArgument("seed") {
                                    type = NavType.LongType
                                },
                            ),
                    ) { entry ->
                        val seed = entry.arguments!!.getLong("seed")
                        val app = LocalContext.current.applicationContext as TetrisApplication
                        val factory = remember(seed) {
                            GameViewModelFactory(app, false, seed)
                        }
                        val vm: GameViewModel =
                            viewModel(
                                key = "versus-$seed",
                                factory = factory,
                            )
                        GameScreen(nav = nav, vm = vm)
                    }
                }
            }
        }
    }
}
