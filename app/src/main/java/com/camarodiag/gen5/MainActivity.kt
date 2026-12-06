package com.camarodiag.gen5

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.core.view.WindowCompat
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalConfiguration
import androidx.activity.viewModels
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import com.camarodiag.gen5.ui.CamaroDiagUpdateCleanup
import com.camarodiag.gen5.auth.CamaroAuthGate
import com.camarodiag.gen5.ui.CamaroDiagApp
import com.camarodiag.gen5.ui.AppLanguageContent
import com.camarodiag.gen5.ui.MainViewModel
import com.camarodiag.gen5.ui.theme.CamaroDiagTheme

class MainActivity : ComponentActivity() {
    private val viewModel: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Install App Check before the first authenticated Cloud Function call.
        AppCheckProvider.install()
        // Recover missed MY_PACKAGE_REPLACED broadcasts after process death:
        // delete downloaded update APKs only if the installed versionCode advanced.
        lifecycleScope.launch(Dispatchers.IO) {
            CamaroDiagUpdateCleanup.cleanupAfterSuccessfulInstall(applicationContext)
        }
        // Keep Compose content within the system bars on Android 10–16.
        WindowCompat.setDecorFitsSystemWindows(window, true)
        setContent {
            val language by viewModel.language.collectAsState()
            val followSystem by viewModel.followSystemLanguage.collectAsState()
            val systemLocale = LocalConfiguration.current.locales[0]
            LaunchedEffect(followSystem, systemLocale) { viewModel.refreshSystemLanguage(systemLocale) }
            AppLanguageContent(language) {
                CamaroDiagTheme {
                    CamaroAuthGate(
                        onAccountChanged = viewModel::onAccountSessionChanged,
                        onAccountDeleted = viewModel::onAccountDeleted
                    ) { openAccount, realLevel, refreshLicense, simulationProfile, accountUid, licenseConfirmed ->
                        val profile = com.camarodiag.gen5.auth.AccountSimulationPolicy.effectiveProfile(
                            simulationProfile, realLevel)
                        val effective = com.camarodiag.gen5.auth.AccountSimulationPolicy.effectiveLevel(realLevel, profile)
                        androidx.compose.runtime.SideEffect {
                            viewModel.setLicenseLevel(realLevel, accountUid, profile, licenseConfirmed)
                        }
                        CamaroDiagApp(
                            viewModel, systemLocale, openAccount,
                            effective, refreshLicense, profile,
                            if (profile != com.camarodiag.gen5.auth.AccountSimulationProfile.REAL) true else licenseConfirmed
                        )
                    }
                }
            }
        }
    }
}
