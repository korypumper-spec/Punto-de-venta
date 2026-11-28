package com.comerciopos.app

import android.app.Application
import com.comerciopos.app.authentication.BootstrapAdminInitializer
import dagger.hilt.android.HiltAndroidApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltAndroidApp
class ComercioPosApp : Application() {

    @Inject
    lateinit var bootstrapAdminInitializer: BootstrapAdminInitializer

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        appScope.launch {
            bootstrapAdminInitializer.ensureInitialSetup()
        }
    }
}
