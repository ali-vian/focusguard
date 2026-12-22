package com.focusguard.app

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Analytics
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.HourglassBottom
import androidx.compose.material.icons.outlined.SearchOff
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.focusguard.app.data.local.PackageCategory
import com.focusguard.app.ui.MainViewModel
import com.focusguard.app.ui.screens.DashboardScreen
import com.focusguard.app.ui.screens.DnsAndLogsScreen
import com.focusguard.app.ui.screens.KeywordsScreen
import com.focusguard.app.ui.screens.ScreenTimeScreen
import com.focusguard.app.ui.theme.BgLight
import com.focusguard.app.ui.theme.BorderHairline
import com.focusguard.app.ui.theme.FocusGuardTheme
import com.focusguard.app.ui.theme.GoogleBlue
import com.focusguard.app.ui.theme.GoogleBlueSoft
import com.focusguard.app.ui.theme.SurfaceWhite
import com.focusguard.app.ui.theme.TextSecondary

private data class NavTab(val label: String, val icon: ImageVector)

class MainActivity : ComponentActivity() {

    private val viewModel: MainViewModel by viewModels()

    private val requestNotifPermission = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                requestNotifPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }

        setContent {
            FocusGuardTheme {
                val state by viewModel.uiState.collectAsStateWithLifecycle()
                val lifecycleOwner = LocalLifecycleOwner.current

                DisposableEffect(lifecycleOwner) {
                    val observer = LifecycleEventObserver { _, event ->
                        if (event == Lifecycle.Event.ON_RESUME) {
                            viewModel.refreshPermissionsAndService()
                        }
                    }
                    lifecycleOwner.lifecycle.addObserver(observer)
                    onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
                }

                val tabs = remember {
                    listOf(
                        NavTab("Beranda", Icons.Outlined.Analytics),
                        NavTab("Kuota", Icons.Outlined.HourglassBottom),
                        NavTab("Keyword", Icons.Outlined.SearchOff),
                        NavTab("DNS & Log", Icons.Outlined.Dns)
                    )
                }
                var selectedTab by remember { mutableIntStateOf(0) }

                Scaffold(
                    modifier = Modifier.fillMaxSize(),
                    containerColor = BgLight,
                    bottomBar = {
                        Column {
                            HorizontalDivider(color = BorderHairline)
                            NavigationBar(
                                containerColor = SurfaceWhite,
                                tonalElevation = 0.dp
                            ) {
                                tabs.forEachIndexed { index, tab ->
                                    NavigationBarItem(
                                        selected = selectedTab == index,
                                        onClick = { selectedTab = index },
                                        icon = { Icon(tab.icon, contentDescription = tab.label) },
                                        label = { Text(tab.label) },
                                        colors = NavigationBarItemDefaults.colors(
                                            selectedIconColor = GoogleBlue,
                                            selectedTextColor = GoogleBlue,
                                            indicatorColor = GoogleBlueSoft,
                                            unselectedIconColor = TextSecondary,
                                            unselectedTextColor = TextSecondary
                                        )
                                    )
                                }
                            }
                        }
                    }
                ) { innerPadding ->
                    Box(modifier = Modifier.padding(innerPadding)) {
                        when (selectedTab) {
                            0 -> DashboardScreen(
                                state = state,
                                onToggleMonitor = viewModel::toggleMonitorService,
                                onRefresh = viewModel::refreshPermissionsAndService
                            )
                            1 -> ScreenTimeScreen(
                                state = state,
                                onAddLimit = viewModel::addOrUpdateAppLimit,
                                onUpdateQuota = viewModel::updateAppLimitQuota,
                                onToggleEnabled = viewModel::setAppLimitEnabled,
                                onDeleteLimit = viewModel::deleteAppLimit,
                                onSetResetTime = viewModel::setResetTime,
                                onSetActiveWindow = viewModel::setActiveWindow,
                                onSetCooldownSeconds = viewModel::setConfirmCooldownSeconds,
                                onReloadApps = viewModel::loadInstalledApps
                            )
                            2 -> KeywordsScreen(
                                state = state,
                                onSetImeEnabled = viewModel::setF2ImeEnabled,
                                onSetA11yEnabled = viewModel::setF2AccessibilityEnabled,
                                onSetBrowserOnly = viewModel::setF2BrowserOnlyMode,
                                onSetRedirectHomeOnMatch = viewModel::setF2RedirectHomeOnMatch,
                                onSetHideKeywords = viewModel::setHideKeywordsInUi,
                                onAddKeyword = viewModel::addKeyword,
                                onToggleKeyword = viewModel::setKeywordEnabled,
                                onDeleteKeyword = viewModel::deleteKeyword,
                                onAddBrowserPackage = { pkg, cb ->
                                    viewModel.addMonitoredPackage(pkg, PackageCategory.BROWSER, cb)
                                },
                                onToggleBrowserPackage = viewModel::setMonitoredPackageEnabled,
                                onDeleteBrowserPackage = viewModel::deleteMonitoredPackage
                            )
                            3 -> DnsAndLogsScreen(
                                state = state,
                                onSetDnsGuardEnabled = viewModel::setF3DnsGuardEnabled,
                                onSetDnsCooldownMs = viewModel::setF3CooldownMillis,
                                onAddDnsPattern = viewModel::addDnsPattern,
                                onToggleDnsPattern = viewModel::setDnsPatternEnabled,
                                onDeleteDnsPattern = viewModel::deleteDnsPattern,
                                onAddSettingsPackage = { pkg, cb ->
                                    viewModel.addMonitoredPackage(pkg, PackageCategory.SETTINGS, cb)
                                },
                                onToggleSettingsPackage = viewModel::setMonitoredPackageEnabled,
                                onDeleteSettingsPackage = viewModel::deleteMonitoredPackage,
                                onClearLogs = viewModel::clearLogs
                            )
                        }
                    }
                }
            }
        }
    }
}
