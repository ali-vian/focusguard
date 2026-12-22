package com.focusguard.app.service

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import com.focusguard.app.util.TimeUtils

/**
 * Mengelola layar blokir penuh SYSTEM_ALERT_WINDOW (F1) bergaya Google Clean Light
 * tanpa tombol snooze/tambah waktu, serta notifikasi pill minimalis untuk F2/F3.
 */
object BlockOverlayManager {

    private val mainHandler = Handler(Looper.getMainLooper())
    private var windowManager: WindowManager? = null
    private var overlayView: View? = null
    private var currentBlockedPackage: String? = null
    private var lastHomeRedirectAt: Long = 0L

    private var bannerView: View? = null
    private val hideBannerRunnable = Runnable { fadeOutAndRemoveBanner() }

    fun isShowing(): Boolean = overlayView != null

    fun currentPackage(): String? = currentBlockedPackage

    fun showHardBlock(
        context: Context,
        packageName: String,
        appLabel: String,
        dailyLimitMinutes: Int,
        nextResetHour: Int,
        nextResetMinute: Int
    ) {
        val appContext = context.applicationContext
        if (!Settings.canDrawOverlays(appContext)) return

        mainHandler.post {
            if (overlayView != null && currentBlockedPackage == packageName) return@post
            removeOverlayInternal()

            val wm = appContext.getSystemService(Context.WINDOW_SERVICE) as WindowManager
            windowManager = wm

            val root = buildHardBlockView(
                context = appContext,
                appLabel = appLabel,
                dailyLimitMinutes = dailyLimitMinutes,
                nextResetText = TimeUtils.formatTimeOfDay(nextResetHour, nextResetMinute),
                onGoHome = {
                    goHome(appContext)
                    removeOverlayInternal()
                }
            )

            val params = WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                    WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON,
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.CENTER
            }

            try {
                wm.addView(root, params)
                overlayView = root
                currentBlockedPackage = packageName
            } catch (_: Exception) {
                overlayView = null
                currentBlockedPackage = null
            }
        }
    }

    fun hideHardBlock() {
        mainHandler.post { removeOverlayInternal() }
    }

    /**
     * Notifikasi pill singkat & simpel bergaya Material 3 / Google Snackbar.
     */
    fun showBriefBanner(
        context: Context,
        title: String,
        subtitle: String = "",
        durationMs: Long = 1600L,
        accentHex: String = "#8AB4F8"
    ) {
        val appContext = context.applicationContext
        if (!Settings.canDrawOverlays(appContext)) return

        mainHandler.post {
            mainHandler.removeCallbacks(hideBannerRunnable)
            removeBannerInternal()

            val wm = appContext.getSystemService(Context.WINDOW_SERVICE) as WindowManager
            windowManager = wm

            val dp = { v: Int ->
                TypedValue.applyDimension(
                    TypedValue.COMPLEX_UNIT_DIP,
                    v.toFloat(),
                    appContext.resources.displayMetrics
                ).toInt()
            }

            val message = if (subtitle.isBlank()) title else title

            val pill = LinearLayout(appContext).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                alpha = 0f
                elevation = dp(6).toFloat()
                setPadding(dp(16), dp(10), dp(18), dp(10))
                background = GradientDrawable().apply {
                    setColor(Color.parseColor("#E6202124"))
                    cornerRadius = dp(24).toFloat()
                }
            }

            val dot = View(appContext).apply {
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(Color.parseColor(accentHex))
                }
            }
            pill.addView(dot, LinearLayout.LayoutParams(dp(8), dp(8)).apply {
                marginEnd = dp(10)
            })

            val label = TextView(appContext).apply {
                text = message
                setTextColor(Color.WHITE)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                setTypeface(typeface, Typeface.NORMAL)
                maxLines = 1
            }
            pill.addView(label)

            val params = WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
                y = dp(44)
            }

            try {
                wm.addView(pill, params)
                bannerView = pill
                pill.animate().alpha(1f).setDuration(140L).start()
                mainHandler.postDelayed(hideBannerRunnable, durationMs)
            } catch (_: Exception) {
                bannerView = null
            }
        }
    }

    private fun fadeOutAndRemoveBanner() {
        val view = bannerView ?: return
        view.animate()
            .alpha(0f)
            .setDuration(160L)
            .withEndAction { removeBannerInternal() }
            .start()
    }

    fun goHome(context: Context) {
        val now = System.currentTimeMillis()
        if (now - lastHomeRedirectAt < 400L) return
        lastHomeRedirectAt = now

        val homeIntent = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_HOME)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK
        }
        try {
            context.startActivity(homeIntent)
        } catch (_: Exception) {
        }
    }

    private fun removeOverlayInternal() {
        val view = overlayView ?: return
        try {
            windowManager?.removeViewImmediate(view)
        } catch (_: Exception) {
        } finally {
            overlayView = null
            currentBlockedPackage = null
        }
    }

    private fun removeBannerInternal() {
        val view = bannerView ?: return
        try {
            windowManager?.removeViewImmediate(view)
        } catch (_: Exception) {
        } finally {
            bannerView = null
        }
    }

    private fun buildHardBlockView(
        context: Context,
        appLabel: String,
        dailyLimitMinutes: Int,
        nextResetText: String,
        onGoHome: () -> Unit
    ): View {
        val dp = { v: Int ->
            TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP,
                v.toFloat(),
                context.resources.displayMetrics
            ).toInt()
        }

        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setBackgroundColor(Color.parseColor("#F8F9FA"))
            setPadding(dp(24), dp(48), dp(24), dp(48))
            isClickable = true
            isFocusable = true
        }

        val card = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(28), dp(36), dp(28), dp(32))
            elevation = dp(2).toFloat()
            background = GradientDrawable().apply {
                setColor(Color.WHITE)
                cornerRadius = dp(24).toFloat()
                setStroke(dp(1), Color.parseColor("#E8EAED"))
            }
        }

        val badge = TextView(context).apply {
            text = "Kuota harian habis"
            setTextColor(Color.parseColor("#D93025"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setTypeface(typeface, Typeface.BOLD)
            setPadding(dp(14), dp(6), dp(14), dp(6))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#FCE8E6"))
                cornerRadius = dp(50).toFloat()
            }
        }

        val title = TextView(context).apply {
            text = appLabel
            setTextColor(Color.parseColor("#202124"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 26f)
            setTypeface(typeface, Typeface.BOLD)
            gravity = Gravity.CENTER
            setPadding(0, dp(20), 0, dp(8))
        }

        val subtitle = TextView(context).apply {
            text = "Batas harian $dailyLimitMinutes menit telah tercapai.\nTidak ada opsi tambah waktu."
            setTextColor(Color.parseColor("#5F6368"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            gravity = Gravity.CENTER
            setLineSpacing(dp(4).toFloat(), 1f)
        }

        val resetInfo = TextView(context).apply {
            text = "Dibuka kembali pukul $nextResetText"
            setTextColor(Color.parseColor("#1A73E8"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            setTypeface(typeface, Typeface.BOLD)
            gravity = Gravity.CENTER
            setPadding(0, dp(16), 0, dp(26))
        }

        val homeButton = Button(context).apply {
            text = "Kembali ke Beranda"
            isAllCaps = false
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            setTypeface(typeface, Typeface.BOLD)
            setPadding(dp(28), dp(14), dp(28), dp(14))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#1A73E8"))
                cornerRadius = dp(24).toFloat()
            }
            setOnClickListener { onGoHome() }
        }

        val footerNote = TextView(context).apply {
            text = "FocusGuard"
            setTextColor(Color.parseColor("#80868B"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            gravity = Gravity.CENTER
            setPadding(0, dp(22), 0, 0)
        }

        card.addView(badge)
        card.addView(title)
        card.addView(subtitle)
        card.addView(resetInfo)
        card.addView(
            homeButton,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        )
        root.addView(
            card,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        )
        root.addView(footerNote)
        return root
    }
}
