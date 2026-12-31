package com.rpgengine.app.ui.navigation

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.material3.*
import androidx.activity.compose.BackHandler
import androidx.compose.ui.platform.LocalFocusManager
import kotlinx.coroutines.launch
import java.util.UUID
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.rpgengine.app.RpgEngineApplication
import com.rpgengine.app.ui.screens.chat.ChatScreen
import com.rpgengine.app.ui.components.SearchTarget
import com.rpgengine.app.ui.components.BulletinHost
import com.rpgengine.app.ui.screens.home.SessionListScreen
import com.rpgengine.app.ui.screens.settings.SettingsScreen

@Composable
fun RpgEngineApp() {
    val context = LocalContext.current
    val container = (context.applicationContext as RpgEngineApplication).appContainer
    val navController = rememberNavController()
    var editSource by remember { mutableStateOf<com.rpgengine.app.data.local.entity.MessageEntity?>(null) }
    var target by remember { mutableStateOf<SearchTarget?>(null) }

    BulletinHost { bulletins, openBulletin ->
        Surface(modifier = Modifier.fillMaxSize()) {
            NavHost(navController = navController, startDestination = "chat?session={id}") {
                composable("chat?session={id}", arguments = listOf(
                    navArgument("id") { type = NavType.StringType; nullable = true; defaultValue = null }
                )) { entry ->
                    val id = rememberSaveable { entry.arguments?.getString("id") ?: container.turns.current ?: UUID.randomUUID().toString() }
                    val drawer = rememberDrawerState(DrawerValue.Closed)
                    val scope = rememberCoroutineScope()
                    val focus = LocalFocusManager.current
                    fun open(next: String, find: SearchTarget? = null) {
                        target = find
                        focus.clearFocus()
                        if (next == id) scope.launch { drawer.close() }
                        else navController.navigate("chat?session=$next") {
                            popUpTo(navController.graph.id) { inclusive = false }
                        }
                    }
                    fun newChat() = open(UUID.randomUUID().toString())
                    fun settings() {
                        scope.launch { drawer.close() }
                        navController.navigate("settings") { launchSingleTop = true }
                    }
                    BackHandler(drawer.isOpen) { scope.launch { drawer.close() } }
                    ModalNavigationDrawer(
                        drawerState = drawer,
                        drawerContent = {
                            ModalDrawerSheet(modifier = Modifier.fillMaxWidth(.84f), drawerContainerColor = MaterialTheme.colorScheme.background) {
                                SessionListScreen(container, id, { open(it) }, ::settings, ::newChat, { open(it.sessionId,it) }, bulletins, openBulletin)
                            }
                        }
                    ) {
                        ChatScreen(container, id, search = target?.takeIf { it.sessionId == id },
                            editSource = editSource, consumeEdit = { editSource = null },
                            onFork = { next, source -> editSource=source; open(next) },
                            onFind = { target = it }, dismissSearch = { target = null }, onHistory = {
                            focus.clearFocus()
                            scope.launch { drawer.open() }
                        }, onOpenSettings = ::settings)
                    }
                }
                composable("settings") {
                    SettingsScreen(
                        container = container,
                        onBack = { navController.popBackStack() }
                    )
                }
            }
        }
    }
}
