package com.scrat.fitroom

import android.app.Application
import com.scrat.fitroom.data.Store
import com.scrat.fitroom.work.SyncWorker

class FitApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Store.init(this)
        SyncWorker.schedule(this)
    }
}
