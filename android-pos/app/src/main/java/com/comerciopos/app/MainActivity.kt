package com.comerciopos.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.comerciopos.app.data.settings.SettingsDataStore
import com.comerciopos.app.domain.model.StoreSettings
import com.comerciopos.app.navigation.PosAppRoot
import com.comerciopos.app.printer.BluetoothPrinterManager
import com.comerciopos.app.ui.theme.ComercioPosTheme
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    @Inject
    lateinit var settingsDataStore: SettingsDataStore

    @Inject
    lateinit var printerManager: BluetoothPrinterManager

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        printerManager.tryAutoReconnectInBackground()

        setContent {
            val settings by settingsDataStore.settingsFlow.collectAsStateWithLifecycle(
                initialValue = StoreSettings()
            )
            ComercioPosTheme(
                themeMode = settings.themeMode,
                fontScaleMultiplier = settings.uiFontScale
            ) {
                PosAppRoot()
            }
        }
    }
}
