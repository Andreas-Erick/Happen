package com.happen.app

import android.app.Application
import android.content.res.Configuration
import com.happen.app.data.*
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

class HappenApp : Application() {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val repository by lazy { Repository(HappenDatabase.open(this), BlsFoods(this, scope), OpenFoodFacts(), SettingsStore(this)) }

    override fun onCreate() {
        super.onCreate()
        ErrorLog.start(this) // first, so it also sees a crash in the code below
        scope.launch { repository.addRomanianNames() }
        scope.launch {
            val day = today()
            combine(repository.dao.entriesBetween(day, Long.MAX_VALUE), repository.dao.target(Long.MAX_VALUE), repository.store.settings) { _, _, _ -> }
                .collectLatest { HappenWidget.refresh(this@HappenApp) }
        }
    }

    /** Colours follow light and dark, the text follows the language. */
    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        scope.launch { HappenWidget.refresh(this@HappenApp) }
    }
}
