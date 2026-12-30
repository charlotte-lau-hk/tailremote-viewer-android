package com.tailremote.viewer

import android.app.Application
import com.tailremote.viewer.data.HostRepository

class TailRemoteApp : Application() {
    lateinit var repository: HostRepository
        private set

    override fun onCreate() {
        super.onCreate()
        repository = HostRepository(this)
    }
}
