package com.restpro.messages

import android.app.Application
import com.restpro.messages.data.local.TransferDatabase
import com.restpro.messages.network.MdnsDiscoveryManager
import com.restpro.messages.network.RestProApiClient
import com.restpro.messages.security.PairingStore
import com.restpro.messages.sync.PairedTransferSyncWorker

class RestProMessagesApp : Application() {
    lateinit var database: TransferDatabase
        private set
    lateinit var pairingStore: PairingStore
        private set
    lateinit var apiClient: RestProApiClient
        private set
    lateinit var mdnsDiscovery: MdnsDiscoveryManager
        private set

    override fun onCreate() {
        super.onCreate()
        database = TransferDatabase.getInstance(this)
        pairingStore = PairingStore(this)
        apiClient = RestProApiClient()
        mdnsDiscovery = MdnsDiscoveryManager(this)
        if (getSharedPreferences("restpro_messages", MODE_PRIVATE).getBoolean("auto_sync", true)) {
            PairedTransferSyncWorker.ensurePeriodicScheduled(this)
        }
        PairedTransferSyncWorker.enqueueImmediate(this)
    }
}
