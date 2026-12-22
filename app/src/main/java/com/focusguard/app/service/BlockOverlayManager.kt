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
 * Mengelola layar blokir penuh SYSTEM_ALERT_WINDOW untuk F1 (Hard Screen Time Limit).
 * Sengaja TIDAK menyediakan tombol tambah waktu / snooze — hanya tombol kembali ke Beranda.
 */
object BlockOverlayManager {

    private val mainHandler = Handler(Looper.getMainLooper())
    private var windowManager: WindowManager? = null
    private var overlayView: View? = null
    private var currentBlockedPackage: String? = null
    private var lastHomeRedirectAt: Long = 0L

    private var bannerView: View? = null
    private val hideBannerRunnable = Runnable { removeBannerInternal() }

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
                    WindowManager.LayoutParams.FLAG_FULLSCREEN or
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
     * Menampilkan banner peringatan singkat di bagian atas layar untuk F2/F3 tanpa mengunci input.
     */
    fun showBriefBanner(context: Context, title: String, subtitle: String, durationMs: Long = 2200L) {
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

            val container = LinearLayout(appContext).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(20), dp(14), dp(20), dp(14))
                background = GradientDrawable().apply {
                    setColor(Color.parseColor("#E61E293B"))
                    cornerRadius = dp(16).toFloat()
                    setStroke(dp(1), Color.parseColor("#F97316"))
                }
            }

            val titleView = TextView(appContext).apply {
                text = title
                setTextColor(Color.parseColor("#FB923C"))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
                setTypeface(typeface, Typeface.BOLD)
            }
            val subView = TextView(appContext).apply {
                text = subtitle
                setTextColor(Color.parseColor("#E2E8F0"))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                setPadding(0, dp(2), 0, 0)
            }
            container.addView(titleView)
            container.addView(subView)

            val params = WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
                y = dp(48)
                horizontalMargin = 0.05f
            }

            try {
                wm.addView(container, params)
                bannerView = container
                mainHandler.postDelayed(hideBannerRunnable, durationMs)
            } catch (_: Exception) {
                bannerView = null
            }
        }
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
            // Abaikan jika launcher tidak merespons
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
            setBackgroundColor(Color.parseColor("#F70B1020"))
            setPadding(dp(28), dp(48), dp(28), dp(48))
            isClickable = true
            isFocusable = true
        }

        val card = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(28), dp(36), dp(28), dp(32))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#131C31"))
                cornerRadius = dp(24).toFloat()
                setStroke(dp(1), Color.parseColor("#334155"))
            }
        }

        val badge = TextView(context).apply {
            text = "BATAS HARIAN TERCAPAI"
            setTextColor(Color.parseColor("#F87171"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setTypeface(typeface, Typeface.BOLD)
            setPadding(dp(14), dp(6), dp(14), dp(6))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#2A151B"))
                cornerRadius = dp(50).toFloat()
                setStroke(dp(1), Color.parseColor("#7F1D1D"))
            }
        }

        val title = TextView(context).apply {
            text = appLabel
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 26f)
            setTypeface(typeface, Typeface.BOLD)
            gravity = Gravity.CENTER
            setPadding(0, dp(22), 0, dp(8))
        }

        val subtitle = TextView(context).apply {
            text = "Kuota harian ($dailyLimitMinutes menit) sudah habis.\nTidak ada opsi geser atau tambah waktu."
            setTextColor(Color.parseColor("#CBD5E1"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            gravity = Gravity.CENTER
            setLineSpacing(dp(4).toFloat(), 1f)
        }

        val resetInfo = TextView(context).apply {
            text = "Akses dibuka kembali pukul $nextResetText"
            setTextColor(Color.parseColor("#38BDF8"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            setTypeface(typeface, Typeface.BOLD)
            gravity = Gravity.CENTER
            setPadding(0, dp(18), 0, dp(28))
        }

        val homeButton = Button(context).apply {
            text = "Kembali ke Beranda"
            isAllCaps = false
            setTextColor(Color.parseColor("#0B1020"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            setTypeface(typeface, Typeface.BOLD)
            setPadding(dp(32), dp(14), dp(32), dp(14))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#38BDF8"))
                cornerRadius = dp(14).toFloat()
            }
            setOnClickListener { onGoHome() }
        }

        val footerNote = TextView(context).apply {
            text = "FocusGuard — Self-control lokal"
            setTextColor(Color.parseColor("#64748B"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            gravity = Gravity.CENTER
            setPadding(0, dp(24), 0, 0)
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
