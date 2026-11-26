package com.duochat.app.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.duochat.app.AppContainer
import com.duochat.app.data.AppSettings
import com.duochat.app.data.FirebaseSetup
import com.duochat.app.ui.auth.AuthScreen
import com.duochat.app.ui.chat.ChatScreen
import com.duochat.app.ui.home.HomeScreen
import com.duochat.app.ui.settings.SettingsScreen
import com.duochat.app.ui.setup.SetupScreen

@Composable
fun AppRoot(container: AppContainer, settings: AppSettings) {
    val ctx = LocalContext.current
    var firebaseReady by remember { mutableStateOf(FirebaseSetup.isReady(ctx)) }
    if (!firebaseReady) {
        SetupScreen(onConnected = { firebaseReady = true })
    } else {
        val uid by container.auth.authState.collectAsStateWithLifecycle(initialValue = container.auth.currentUid)
        val current = uid
        if (current == null) {
            AuthScreen(auth = container.auth)
        } else {
            key(current) {
                MainNav(container = container, settings = settings, myUid = current)
            }
        }
    }
}

@Composable
private fun MainNav(container: AppContainer, settings: AppSettings, myUid: String) {
    val nav = rememberNavController()
    NavHost(navController = nav, startDestination = "home") {
        composable("home") {
            HomeScreen(
                container = container,
                myUid = myUid,
                onOpenChat = { other -> nav.navigate("chat/$other") },
                onSettings = { nav.navigate("settings") },
            )
        }
        composable(
            route = "chat/{uid}",
            arguments = listOf(navArgument("uid") { type = NavType.StringType }),
        ) { entry ->
            val other = entry.arguments?.getString("uid").orEmpty()
            ChatScreen(
                container = container,
                settings = settings,
                myUid = myUid,
                otherUid = other,
                onBack = { nav.popBackStack() },
            )
        }
        composable("settings") {
            SettingsScreen(
                container = container,
                settings = settings,
                onBack = { nav.popBackStack() },
            )
        }
    }
}
