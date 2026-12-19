package com.chandra.notiq

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.chandra.notiq.data.NotiqStore
import com.chandra.notiq.data.Reminders
import com.chandra.notiq.ui.NotiqApp
import com.chandra.notiq.ui.theme.NotiqTheme

class MainActivity : ComponentActivity() {
    private val store: NotiqStore by viewModels()
    private var openId by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        Reminders.ensureChannel(this)
        openId = intent?.getStringExtra("open")
        if (savedInstanceState == null && intent?.getBooleanExtra("new", false) == true) openId = store.create("note").id
        setContent {
            NotiqTheme(store.prefs) { NotiqApp(store, openId) }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        openId = intent.getStringExtra("open")
        intent.getStringExtra("open")?.let { store.openId = it }
        if (intent.getBooleanExtra("new", false)) store.openId = store.create("note").id
    }

    override fun onStart() {
        super.onStart()
        store.reload()
    }
}
