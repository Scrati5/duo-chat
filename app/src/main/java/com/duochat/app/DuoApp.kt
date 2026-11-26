package com.duochat.app

import android.app.Application
import com.duochat.app.data.AuthRepository
import com.duochat.app.data.ChatRepository
import com.duochat.app.data.FirebaseSetup
import com.duochat.app.data.SettingsRepository

class DuoApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        FirebaseSetup.initIfPossible(this)
        container = AppContainer(this)
    }
}

/** Simple manual DI. Firebase-backed repos are lazy because Firebase may be configured at runtime. */
class AppContainer(app: Application) {
    val settings = SettingsRepository(app)
    val auth: AuthRepository by lazy { AuthRepository() }
    val chats: ChatRepository by lazy { ChatRepository() }
}
