package com.example

import android.app.Application
import com.example.data.local.NexusDatabase
import com.example.data.repository.NexusRepository
import com.example.network.HotspotClientManager
import com.example.network.LocalHotspotManager

class NexusApplication : Application() {
    lateinit var database: NexusDatabase
        private set
    lateinit var repository: NexusRepository
        private set
    lateinit var hotspotManager: LocalHotspotManager
        private set
    lateinit var hotspotClientManager: HotspotClientManager
        private set

    override fun onCreate() {
        super.onCreate()
        database = NexusDatabase.getInstance(this)
        repository = NexusRepository(database.nexusDao())
        hotspotManager = LocalHotspotManager(this)
        hotspotClientManager = HotspotClientManager(this)
    }
}
