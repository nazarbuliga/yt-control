package com.example.ytgeminicontrol.service

import android.content.Context
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.provider.Settings
import android.text.InputType
import android.util.Log
import android.util.TypedValue
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.EditText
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

    private enum class OverlayMode {
        NONE,
        BLOCK,
        PIN_LOCK
    }

    private val showingFlag = AtomicBoolean(false)
    private var currentMode: OverlayMode = OverlayMode.NONE
    private var overlayView: FrameLayout? = null
    private var cardView: LinearLayout? = null
    private var titleView: TextView? = null
    private var messageView: TextView? = null
    private var dismissButton: Button? = null
    private var pinInputView: EditText? = null
    private var pinErrorView: TextView? = null
    private var cancelButton: Button? = null
    private var currentMessage: String? = null
    private var currentIsDark: Boolean? = null
    private var currentLanguageTag: String? = null

    val isShowing: Boolean
        get() = showingFlag.get()

    val isPinOverlayShowing: Boolean
        get() = showingFlag.get() && currentMode == OverlayMode.PIN_LOCK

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
            if (currentMode == OverlayMode.PIN_LOCK) {
                Log.d(TAG, "show: skipping block overlay because PIN lock overlay is active")
                return false
            }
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
        val params = createLayoutParams(forPinInput = false)

        return try {
            wm.addView(container, params)
            overlayView = container
            currentMode = OverlayMode.BLOCK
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
     * Idempotently shows a focusable PIN overlay for Strict Mode settings protection.
     * Supports soft-keyboard input by omitting `FLAG_NOT_FOCUSABLE` for this overlay only.
     */
    fun showPinLockOverlay(
        themeMode: AppThemeMode = AppThemeMode.SYSTEM,
        languageTag: String = "",
        onVerifyPin: (String) -> Boolean,
        onUnlocked: () -> Unit,
        onCancel: () -> Unit
    ): Boolean {
        if (!Settings.canDrawOverlays(context)) {
            return false
        }
        val wm = windowManager ?: return false
        val isDark = resolveIsDarkTheme(themeMode)
        val localizedContext = resolveLocalizedContext(languageTag)
        val resolvedTitle = localizedContext.getString(R.string.strict_mode_pin_title)
        val resolvedDesc = localizedContext.getString(R.string.strict_mode_pin_desc)
        val resolvedHint = localizedContext.getString(R.string.strict_mode_pin_hint)
        val resolvedUnlock = localizedContext.getString(R.string.strict_mode_pin_unlock)
        val resolvedCancel = localizedContext.getString(R.string.strict_mode_pin_cancel)
        val resolvedError = localizedContext.getString(R.string.strict_mode_pin_error)

        if (overlayView != null) {
            if (currentMode == OverlayMode.PIN_LOCK) {
                showingFlag.set(true)
                if (currentLanguageTag != languageTag) {
                    currentLanguageTag = languageTag
                    titleView?.text = resolvedTitle
                    messageView?.text = resolvedDesc
                    pinInputView?.hint = resolvedHint
                    dismissButton?.text = resolvedUnlock
                    cancelButton?.text = resolvedCancel
                    if (pinErrorView?.visibility == View.VISIBLE) {
                        pinErrorView?.text = resolvedError
                    }
                }
                if (currentIsDark != isDark) {
                    currentIsDark = isDark
                    applyThemeColors(isDark)
                }
                return true
            }
            // Replace non-PIN blocking overlay with Strict Mode PIN lock overlay
            hide()
        }

        val container = createPinOverlayView(
            titleText = resolvedTitle,
            descText = resolvedDesc,
            hintText = resolvedHint,
            unlockText = resolvedUnlock,
            cancelText = resolvedCancel,
            errorText = resolvedError,
            isDark = isDark,
            onVerifyPin = onVerifyPin,
            onUnlocked = onUnlocked,
            onCancel = onCancel
        )
        val params = createLayoutParams(forPinInput = true)

        return try {
            wm.addView(container, params)
            overlayView = container
            currentMode = OverlayMode.PIN_LOCK
            currentMessage = resolvedDesc
            currentIsDark = isDark
            currentLanguageTag = languageTag
            showingFlag.set(true)
            pinInputView?.post {
                pinInputView?.requestFocus()
                val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
                pinInputView?.let { imm?.showSoftInput(it, InputMethodManager.SHOW_IMPLICIT) }
            }
            Log.d(TAG, "showPinLockOverlay: added PIN lock overlay (dark=$isDark)")
            true
        } catch (e: Exception) {
            Log.w(TAG, "Failed to add PIN lock overlay", e)
            clearRefs()
            false
        }
    }

    /**
     * Safely removes the overlay from [WindowManager] if visible.
     */
    fun hide() {
        val view = overlayView ?: run {
            currentMode = OverlayMode.NONE
            showingFlag.set(false)
            return
        }
        if (currentMode == OverlayMode.PIN_LOCK) {
            runCatching {
                val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
                imm?.hideSoftInputFromWindow(view.windowToken, 0)
            }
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
        pinInputView = null
        pinErrorView = null
        cancelButton = null
        currentMessage = null
        currentIsDark = null
        currentLanguageTag = null
        currentMode = OverlayMode.NONE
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

    private fun createLayoutParams(forPinInput: Boolean): WindowManager.LayoutParams {
        // Explicitly omit FLAG_NOT_FOCUSABLE so both KEYCODE_BACK and PIN EditText keyboard work.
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
            if (forPinInput) {
                softInputMode = WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE or
                    WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
            }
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

    private fun createPinOverlayView(
        titleText: String,
        descText: String,
        hintText: String,
        unlockText: String,
        cancelText: String,
        errorText: String,
        isDark: Boolean,
        onVerifyPin: (String) -> Boolean,
        onUnlocked: () -> Unit,
        onCancel: () -> Unit
    ): FrameLayout {
        val handleCancel = {
            hide()
            onCancel()
        }

        val root = object : FrameLayout(context) {
            override fun dispatchKeyEvent(event: KeyEvent): Boolean {
                if (event.keyCode == KeyEvent.KEYCODE_BACK && event.action == KeyEvent.ACTION_UP) {
                    handleCancel()
                    return true
                }
                return super.dispatchKeyEvent(event)
            }
        }.apply {
            isClickable = true
            isFocusable = true
            isFocusableInTouchMode = true
        }
        overlayView = root

        val card = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            val padH = dp(28)
            val padV = dp(28)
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

        val desc = TextView(context).apply {
            text = descText
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            gravity = Gravity.CENTER
            setLineSpacing(dp(2).toFloat(), 1.2f)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = dp(10)
            }
        }
        messageView = desc

        val pinInput = EditText(context).apply {
            hint = hintText
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD
            maxLines = 1
            gravity = Gravity.CENTER
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
            imeOptions = EditorInfo.IME_ACTION_DONE
            setPadding(dp(16), dp(12), dp(16), dp(12))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = dp(18)
            }
        }
        pinInputView = pinInput

        val errorLabel = TextView(context).apply {
            text = errorText
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            gravity = Gravity.CENTER
            visibility = View.GONE
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = dp(8)
            }
        }
        pinErrorView = errorLabel

        val attemptUnlock = {
            val entered = pinInput.text?.toString().orEmpty().trim()
            if (entered.isNotEmpty() && onVerifyPin(entered)) {
                errorLabel.visibility = View.GONE
                hide()
                onUnlocked()
            } else {
                errorLabel.visibility = View.VISIBLE
                pinInput.setText("")
                pinInput.requestFocus()
            }
        }

        pinInput.setOnEditorActionListener { _, actionId, event ->
            if (actionId == EditorInfo.IME_ACTION_DONE ||
                (event?.keyCode == KeyEvent.KEYCODE_ENTER && event.action == KeyEvent.ACTION_UP)
            ) {
                attemptUnlock()
                true
            } else {
                false
            }
        }

        val unlockBtn = Button(context).apply {
            text = unlockText
            isAllCaps = false
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            minimumHeight = dp(48)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = dp(18)
            }
            setOnClickListener { attemptUnlock() }
        }
        dismissButton = unlockBtn

        val cancelBtn = Button(context).apply {
            text = cancelText
            isAllCaps = false
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            minimumHeight = dp(44)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = dp(8)
            }
            setOnClickListener { handleCancel() }
        }
        cancelButton = cancelBtn

        card.addView(title)
        card.addView(desc)
        card.addView(pinInput)
        card.addView(errorLabel)
        card.addView(unlockBtn)
        card.addView(cancelBtn)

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
        // Calm wellness palette matching FocusTubeColors in Theme.kt
        val backdropColor = if (isDark) Color.parseColor("#F5151311") else Color.parseColor("#F2F7F3EE")
        val cardColor = if (isDark) Color.parseColor("#FF1E1B18") else Color.parseColor("#FFFFFDFB")
        val cardStrokeColor = if (isDark) Color.parseColor("#FF342F2A") else Color.parseColor("#FFE5DDD2")
        val titleColor = if (isDark) Color.parseColor("#FFF4EFE9") else Color.parseColor("#FF2A2622")
        val msgColor = if (isDark) Color.parseColor("#FFBDB4A8") else Color.parseColor("#FF625A51")
        val btnBgColor = if (isDark) Color.parseColor("#FFE08B5E") else Color.parseColor("#FFB5582C")
        val btnFgColor = if (isDark) Color.parseColor("#FF1A1410") else Color.WHITE
        val inputBgColor = if (isDark) Color.parseColor("#FF24201C") else Color.parseColor("#FFFAF6F1")
        val errorColor = if (isDark) Color.parseColor("#FFE89B8B") else Color.parseColor("#FF8E3D2E")

        overlayView?.setBackgroundColor(backdropColor)
        cardView?.background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(28).toFloat()
            setColor(cardColor)
            setStroke(dp(1), cardStrokeColor)
        }
        titleView?.setTextColor(titleColor)
        messageView?.setTextColor(msgColor)
        pinInputView?.apply {
            setTextColor(titleColor)
            setHintTextColor(msgColor)
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(14).toFloat()
                setColor(inputBgColor)
                setStroke(dp(1), cardStrokeColor)
            }
        }
        pinErrorView?.setTextColor(errorColor)
        dismissButton?.apply {
            setTextColor(btnFgColor)
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(16).toFloat()
                setColor(btnBgColor)
            }
        }
        cancelButton?.apply {
            setTextColor(titleColor)
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(16).toFloat()
                setColor(Color.TRANSPARENT)
                setStroke(dp(1), cardStrokeColor)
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
