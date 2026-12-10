package com.workmate.app

import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.workmate.app.core.notify.AndroidNotifier
import com.workmate.app.core.security.ThemeMode
import com.workmate.app.ui.MainViewModel
import com.workmate.app.ui.lock.LockScreen
import com.workmate.app.ui.login.LoginScreen
import com.workmate.app.ui.navigation.MainScaffold
import com.workmate.app.ui.theme.WorkMateTheme
import dagger.hilt.android.AndroidEntryPoint

/** AppCompatActivity: per-app language switching, and a FragmentActivity for BiometricPrompt. */
@AndroidEntryPoint
class MainActivity : AppCompatActivity() {
    private val vm: MainViewModel by viewModels()

    @OptIn(ExperimentalComposeUiApi::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) vm.openDestination(intent?.getStringExtra(AndroidNotifier.EXTRA_DESTINATION))

        setContent {
            val theme by vm.theme.collectAsStateWithLifecycle()
            val dark = when (theme) { ThemeMode.SYSTEM -> isSystemInDarkTheme(); ThemeMode.DARK -> true; ThemeMode.LIGHT -> false }
            WorkMateTheme(darkTheme = dark) {
                // testTagsAsResourceId: lets UiAutomator (benchmarks, baseline profile) find Compose test tags
                Surface(Modifier.fillMaxSize().semantics { testTagsAsResourceId = true }, color = MaterialTheme.colorScheme.background) {
                    val loaded by vm.loaded.collectAsStateWithLifecycle()
                    val session by vm.session.collectAsStateWithLifecycle()
                    val locked by vm.locked.collectAsStateWithLifecycle()
                    val destination by vm.destination.collectAsStateWithLifecycle()
                    val s = session
                    when {
                        !loaded -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                        s == null -> LoginScreen()
                        locked -> LockScreen(s.user.name, onUnlocked = vm::unlock, onSignOut = { vm.logout() })
                        // key: a different account gets a fresh navigation stack and fresh screens
                        else -> key(s.user.id) { MainScaffold(s.user, destination, vm::consumeDestination) }
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        vm.openDestination(intent.getStringExtra(AndroidNotifier.EXTRA_DESTINATION))
    }
}
