package com.example.ytgeminicontrol.service

import android.content.Context
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.provider.Settings
import android.util.Log
import android.util.TypedValue
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatDelegate
import com.example.ytgeminicontrol.R
import com.example.ytgeminicontrol.domain.model.AppThemeMode
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Manages a full-screen [WindowManager] overlay (`TYPE_APPLICATION_OVERLAY`)
 * shown on top of YouTube (including Picture-in-Picture and split-screen)
 * when a video is blocked or the daily limit is reached.
 *
 * View mutations must be called on the main thread; [isShowing] is thread-safe.
 */
class BlockOverlayManager(
    private val context: Context,
    private val onDismiss: () -> Unit
) {
    private val windowManager: WindowManager? =
        context.getSystemService(Context.WINDOW_SERVICE) as? WindowManager

    private val showingFlag = AtomicBoolean(false)
    private var overlayView: FrameLayout? = null
    private var cardView: LinearLayout? = null
    private var titleView: TextView? = null
    private var messageView: TextView? = null
    private var dismissButton: Button? = null
    private var currentMessage: String? = null
    private var currentIsDark: Boolean? = null
    private var currentLanguageTag: String? = null

    val isShowing: Boolean
        get() = showingFlag.get()

    /**
     * Idempotently shows the full-screen blocking overlay.
     * If the overlay is already attached/added to [WindowManager], it is never removed
     * or recreated — only the text/theme styling are updated in place when changed.
     * Returns `true` if the overlay is currently visible on screen.
     */
    fun show(
        message: String,
        themeMode: AppThemeMode = AppThemeMode.SYSTEM,
        languageTag: String = ""
    ): Boolean {
        if (!Settings.canDrawOverlays(context)) {
            return false
        }
        val wm = windowManager ?: return false
        val isDark = resolveIsDarkTheme(themeMode)
        val localizedContext = resolveLocalizedContext(languageTag)
        val resolvedTitle = localizedContext.getString(R.string.overlay_title)
        val resolvedDismiss = localizedContext.getString(R.string.overlay_dismiss)

        val existing = overlayView
        if (existing != null) {
            showingFlag.set(true)
            if (currentMessage != message) {
                currentMessage = message
                messageView?.text = message
            }
            if (currentLanguageTag != languageTag) {
                currentLanguageTag = languageTag
                titleView?.text = resolvedTitle
                dismissButton?.text = resolvedDismiss
            }
            if (currentIsDark != isDark) {
                currentIsDark = isDark
                applyThemeColors(isDark)
            }
            Log.d(TAG, "show: overlay already visible (attached=${existing.isAttachedToWindow}), skipping recreate")
            return true
        }

        val container = createOverlayView(
            titleText = resolvedTitle,
            message = message,
            dismissText = resolvedDismiss,
            isDark = isDark
        )
        val params = createLayoutParams()

        return try {
            wm.addView(container, params)
            overlayView = container
            currentMessage = message
            currentIsDark = isDark
            currentLanguageTag = languageTag
            showingFlag.set(true)
            Log.d(TAG, "show: added blocking overlay (dark=$isDark, lang=${languageTag.ifBlank { "system" }})")
            true
        } catch (e: Exception) {
            Log.w(TAG, "Failed to add blocking overlay", e)
            clearRefs()
            false
        }
    }

    /**
     * Safely removes the overlay from [WindowManager] if visible.
     */
    fun hide() {
        val view = overlayView ?: run {
            showingFlag.set(false)
            return
        }
        clearRefs()
        runCatching {
            windowManager?.removeViewImmediate(view)
        }.onFailure {
            runCatching { windowManager?.removeView(view) }
        }
        Log.d(TAG, "hide: removed blocking overlay")
    }

    private fun clearRefs() {
        overlayView = null
        cardView = null
        titleView = null
        messageView = null
        dismissButton = null
        currentMessage = null
        currentIsDark = null
        currentLanguageTag = null
        showingFlag.set(false)
    }

    private fun resolveIsDarkTheme(themeMode: AppThemeMode): Boolean = when (themeMode) {
        AppThemeMode.LIGHT -> false
        AppThemeMode.DARK -> true
        AppThemeMode.SYSTEM -> {
            val nightMask = context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
            nightMask == Configuration.UI_MODE_NIGHT_YES
        }
    }

    private fun resolveLocalizedContext(languageTag: String): Context {
        val effectiveTag = languageTag.trim().ifBlank {
            AppCompatDelegate.getApplicationLocales().toLanguageTags()
                .substringBefore(',')
                .trim()
        }
        if (effectiveTag.isBlank()) return context
        val locale = Locale.forLanguageTag(effectiveTag)
        val config = Configuration(context.resources.configuration)
        config.setLocale(locale)
        return context.createConfigurationContext(config)
    }

    private fun createLayoutParams(): WindowManager.LayoutParams {
        val flags = WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON

        return WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            flags,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.CENTER
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }
    }

    private fun createOverlayView(
        titleText: String,
        message: String,
        dismissText: String,
        isDark: Boolean
    ): FrameLayout {
        val root = object : FrameLayout(context) {
            override fun dispatchKeyEvent(event: KeyEvent): Boolean {
                if (event.keyCode == KeyEvent.KEYCODE_BACK && event.action == KeyEvent.ACTION_UP) {
                    onDismiss()
                    return true
                }
                return super.dispatchKeyEvent(event)
            }
        }.apply {
            isClickable = true
            isFocusable = true
            isFocusableInTouchMode = true
            requestFocus()
        }
        overlayView = root

        val card = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            val padH = dp(28)
            val padV = dp(32)
            setPadding(padH, padV, padH, padV)
        }
        cardView = card

        val title = TextView(context).apply {
            text = titleText
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f)
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            gravity = Gravity.CENTER
        }
        titleView = title

        val msg = TextView(context).apply {
            text = message
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            gravity = Gravity.CENTER
            setLineSpacing(dp(2).toFloat(), 1.2f)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = dp(12)
            }
        }
        messageView = msg

        val button = Button(context).apply {
            text = dismissText
            isAllCaps = false
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            minimumHeight = dp(48)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = dp(24)
            }
            setOnClickListener {
                onDismiss()
            }
        }
        dismissButton = button

        card.addView(title)
        card.addView(msg)
        card.addView(button)

        val cardParams = FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.WRAP_CONTENT,
            Gravity.CENTER
        ).apply {
            marginStart = dp(24)
            marginEnd = dp(24)
        }
        root.addView(card, cardParams)
        applyThemeColors(isDark)
        return root
    }

    private fun applyThemeColors(isDark: Boolean) {
        val backdropColor = if (isDark) Color.parseColor("#F50F1115") else Color.parseColor("#F2F6F6F7")
        val cardColor = if (isDark) Color.parseColor("#FF171A21") else Color.parseColor("#FFFFFFFF")
        val cardStrokeColor = if (isDark) Color.parseColor("#FF2A2F3A") else Color.parseColor("#FFE4E5E9")
        val titleColor = if (isDark) Color.parseColor("#FFF3F4F6") else Color.parseColor("#FF18181B")
        val msgColor = if (isDark) Color.parseColor("#FFB4BAC5") else Color.parseColor("#FF555963")
        val btnBgColor = if (isDark) Color.parseColor("#FFE5E7EB") else Color.parseColor("#FF232429")
        val btnFgColor = if (isDark) Color.parseColor("#FF111318") else Color.WHITE

        overlayView?.setBackgroundColor(backdropColor)
        cardView?.background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(20).toFloat()
            setColor(cardColor)
            setStroke(dp(1), cardStrokeColor)
        }
        titleView?.setTextColor(titleColor)
        messageView?.setTextColor(msgColor)
        dismissButton?.apply {
            setTextColor(btnFgColor)
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(12).toFloat()
                setColor(btnBgColor)
            }
        }
    }

    private fun dp(value: Int): Int =
        TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            value.toFloat(),
            context.resources.displayMetrics
        ).toInt()

    private companion object {
        private const val TAG = "BlockOverlayManager"
    }
}
