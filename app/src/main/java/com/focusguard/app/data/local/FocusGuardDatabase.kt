package com.focusguard.app.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        AppLimitEntity::class,
        BlockedKeywordEntity::class,
        DnsPatternEntity::class,
        MonitoredPackageEntity::class,
        EventLogEntity::class
    ],
    version = 1,
    exportSchema = true
)
abstract class FocusGuardDatabase : RoomDatabase() {
    abstract fun appLimitDao(): AppLimitDao
    abstract fun blockedKeywordDao(): BlockedKeywordDao
    abstract fun dnsPatternDao(): DnsPatternDao
    abstract fun monitoredPackageDao(): MonitoredPackageDao
    abstract fun eventLogDao(): EventLogDao

    companion object {
        @Volatile
        private var INSTANCE: FocusGuardDatabase? = null

        fun getInstance(context: Context): FocusGuardDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    FocusGuardDatabase::class.java,
                    "focusguard.db"
                )
                    .fallbackToDestructiveMigration()
                    .build()
                    .also { INSTANCE = it }
            }
        }

        val DEFAULT_DNS_PATTERNS = listOf(
            "private dns",
            "dns pribadi",
            "private dns provider hostname",
            "nama host penyedia dns pribadi",
            "dns.google",
            "dns pribadi otomatis",
            "privates dns",
            "dns privé",
            "dns privado"
        )

        val DEFAULT_SETTINGS_PACKAGES = listOf(
            "com.android.settings",
            "com.samsung.android.settings.intelligence",
            "com.miui.securitycenter",
            "com.coloros.wirelesssettings",
            "com.oplus.wirelesssettings",
            "com.vivo.settings",
            "com.huawei.systemmanager"
        )

        val DEFAULT_BROWSER_PACKAGES = listOf(
            "com.android.chrome",
            "com.chrome.beta",
            "com.chrome.dev",
            "com.google.android.googlequicksearchbox",
            "org.mozilla.firefox",
            "org.mozilla.fenix",
            "com.brave.browser",
            "com.microsoft.emmx",
            "com.opera.browser",
            "com.opera.mini.native",
            "com.opera.gx",
            "com.sec.android.app.sbrowser",
            "com.duckduckgo.mobile.android",
            "com.vivaldi.browser",
            "com.kiwibrowser.browser",
            "org.cromite.cromite",
            "com.mi.globalbrowser",
            "com.android.browser",
            "com.heytap.browser",
            "com.coloros.browser",
            "com.oppo.browser",
            "com.vivo.browser",
            "com.UCMobile.intl",
            "com.yandex.browser",
            "com.ecosia.android"
        )
    }
}
