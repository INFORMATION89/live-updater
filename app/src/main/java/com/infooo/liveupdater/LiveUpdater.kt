package com.infooo.liveupdater

import android.app.Application
import androidx.room.Room
import com.infooo.liveupdater.data.HistoryDatabase
import com.infooo.liveupdater.data.PreferenceStore
import com.infooo.liveupdater.ui.cleanupLab

class LiveUpdater : Application() {
    internal val runtime by lazy {
        cleanupLab(this)
        val db = Room.databaseBuilder(this, HistoryDatabase::class.java, "history.db").build()
        Runtime(this, PreferenceStore(this), db.history())
    }
}
