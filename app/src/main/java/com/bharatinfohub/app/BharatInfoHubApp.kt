package com.bharatinfohub.app

import android.app.Application
import com.bharatinfohub.app.data.HttpPool
import com.bharatinfohub.app.data.NetworkMonitor
import com.bharatinfohub.app.data.UserPreferencesStore

class BharatInfoHubApp : Application() {
    lateinit var preferencesStore: UserPreferencesStore
        private set

    lateinit var networkMonitor: NetworkMonitor
        private set

    override fun onCreate() {
        super.onCreate()
        HttpPool.init(this)
        preferencesStore = UserPreferencesStore(this)
        networkMonitor = NetworkMonitor(this)
    }
}
