package com.pokescan.ai

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pokescan.ai.ui.auth.*
import com.pokescan.ai.ui.panel.*
import dagger.hilt.android.AndroidEntryPoint

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            val colors = darkColorScheme(
                primary = Color(0xFF63F5D0), onPrimary = Color(0xFF002921),
                secondary = Color(0xFFA9BCFF), background = Color(0xFF0C1019),
                surface = Color(0xFF151E2D), surfaceVariant = Color(0xFF202C3D),
                onSurface = Color(0xFFF0F5FF), onBackground = Color(0xFFF0F5FF)
            )
            MaterialTheme(colorScheme = colors) {
                Surface(Modifier.fillMaxSize(), color = colors.background) {
                    if (BuildConfig.LOCAL_MODE) {
                        val id = androidx.compose.runtime.saveable.rememberSaveable { java.util.UUID.randomUUID().toString() }
                        val panel: PanelViewModel = hiltViewModel(key = id)
                        PanelScreen("Modo autónomo", panel, logout = null)
                    } else {
                        val auth: AuthViewModel = hiltViewModel()
                        val session by auth.session.collectAsStateWithLifecycle()
                        val user = session.user
                        if (user == null) LoginScreen(this, auth, session)
                        else key(user.uid) {
                            val id = androidx.compose.runtime.saveable.rememberSaveable { java.util.UUID.randomUUID().toString() }
                            val panel: PanelViewModel = hiltViewModel(key = id)
                            PanelScreen(user.email.orEmpty(), panel) {
                                auth.logout()
                            }
                        }
                    }
                }
            }
        }
    }
}
