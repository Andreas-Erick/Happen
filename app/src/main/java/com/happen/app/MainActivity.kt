package com.happen.app

import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.runtime.*
import com.happen.app.ui.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import java.time.Duration
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime

class MainActivity : AppCompatActivity() {
    private val vm: HappenViewModel by viewModels()
    private val openAdd = MutableStateFlow(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) openAdd.value = intent.action == ACTION_ADD
        setContent {
            val settings = vm.settings.collectAsState().value ?: return@setContent
            LaunchedEffect(Unit) {
                while (true) { delay(untilMidnight()); vm.refreshToday() }
            }
            HappenTheme(Accent.of(settings.accent)) { HappenNavigation(vm, openAdd) }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.action == ACTION_ADD) openAdd.value = true
    }

    override fun onResume() {
        super.onResume()
        vm.refreshToday()
    }

    private fun untilMidnight() =
        Duration.between(ZonedDateTime.now(), LocalDate.now().plusDays(1).atStartOfDay(ZoneId.systemDefault())).toMillis().coerceAtLeast(0) + 1000

    companion object { const val ACTION_ADD = "com.happen.app.ADD" }
}
