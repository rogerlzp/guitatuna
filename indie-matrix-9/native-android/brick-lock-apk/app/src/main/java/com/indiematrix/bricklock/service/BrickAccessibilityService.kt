package com.indiematrix.bricklock.service

import android.accessibilityservice.AccessibilityService
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.text.TextUtils
import android.view.accessibility.AccessibilityEvent
import android.view.inputmethod.InputMethodManager
import com.indiematrix.bricklock.LockInterceptActivity
import com.indiematrix.bricklock.audio.MechanicalFeedback
import com.indiematrix.bricklock.data.BrickLockRepository
import com.indiematrix.bricklock.data.UsageStatsScanner
import com.indiematrix.bricklock.widget.BrickAppWidgetProvider
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.lang.ref.WeakReference

class BrickAccessibilityService : AccessibilityService() {

    private var lastInterceptedPkg: String = ""
    private var lastInterceptTimeMs: Long = 0L

    override fun onServiceConnected() {
        super.onServiceConnected()
        instanceRef = WeakReference(this)
        _isConnectedFlow.value = true
        BrickLockRepository.ensureInitialized(this)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        if (event.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return

        val foregroundPkg = event.packageName?.toString()?.takeIf { it.isNotBlank() } ?: return

        // 1. 排除自身、系统UI、电话拨号/紧急呼叫、输入法与系统桌面
        if (isSystemSafeWhitelisted(foregroundPkg)) return

        // 2. 检查当前是否处于硬核锁机状态（含定时锁到期自动释放）
        if (!BrickLockRepository.isLockedNow(this)) return

        val state = BrickLockRepository.state.value
        if (foregroundPkg !in state.blockedPackages) return

        // 3. 900ms 防抖保护，避免窗口动画连续派发重复拉起
        val now = System.currentTimeMillis()
        if (foregroundPkg == lastInterceptedPkg && (now - lastInterceptTimeMs) < 900L) {
            return
        }
        lastInterceptedPkg = foregroundPkg
        lastInterceptTimeMs = now

        val appLabel = UsageStatsScanner.resolveAppLabel(this, foregroundPkg)
        BrickLockRepository.recordInterception(this, appLabel)
        MechanicalFeedback.playInterceptWarning(this)
        BrickAppWidgetProvider.updateAllWidgets(this)

        // 4. 毫秒级拉起全屏黑金工业风硬核拦截盾 Activity
        val interceptIntent = Intent(this, LockInterceptActivity::class.java).apply {
            addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP or
                    Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS
            )
            putExtra(LockInterceptActivity.EXTRA_BLOCKED_PACKAGE, foregroundPkg)
            putExtra(LockInterceptActivity.EXTRA_BLOCKED_APP_NAME, appLabel)
        }
        runCatching { startActivity(interceptIntent) }
    }

    override fun onInterrupt() {
        // 无障碍服务中断回调
    }

    override fun onDestroy() {
        _isConnectedFlow.value = false
        instanceRef = null
        super.onDestroy()
    }

    private fun isSystemSafeWhitelisted(pkg: String): Boolean {
        if (pkg == packageName) return true
        if (pkg in STATIC_SAFE_PACKAGES) return true
        if (pkg.contains("dialer", ignoreCase = true) ||
            pkg.contains("incallui", ignoreCase = true) ||
            pkg.contains("telecom", ignoreCase = true) ||
            pkg.contains("emergency", ignoreCase = true) ||
            pkg.contains("permissioncontroller", ignoreCase = true)
        ) {
            return true
        }
        // 排除默认系统桌面 Launcher
        val launchers = UsageStatsScanner.resolveDefaultLauncherPackages(this)
        if (pkg in launchers) return true

        // 排除当前已启用的软键盘输入法，确保输入 45 字清醒誓言时键盘不被误杀
        val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
        val imePackages = imm?.enabledInputMethodList?.map { it.packageName }?.toSet().orEmpty()
        if (pkg in imePackages) return true

        return false
    }

    companion object {
        private val STATIC_SAFE_PACKAGES = setOf(
            "android",
            "com.android.systemui",
            "com.android.settings",
            "com.android.phone",
            "com.android.NFC",
            "com.android.nfc"
        )

        @Volatile
        private var instanceRef: WeakReference<BrickAccessibilityService>? = null

        private val _isConnectedFlow = MutableStateFlow(false)
        val isConnectedFlow: StateFlow<Boolean> = _isConnectedFlow.asStateFlow()

        fun isAccessibilityEnabled(context: Context): Boolean {
            if (_isConnectedFlow.value && instanceRef?.get() != null) return true
            val expectedComponent = ComponentName(context, BrickAccessibilityService::class.java)
            val enabledServices = Settings.Secure.getString(
                context.contentResolver,
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
            ) ?: return false

            val splitter = TextUtils.SimpleStringSplitter(':')
            splitter.setString(enabledServices)
            while (splitter.hasNext()) {
                val componentNameString = splitter.next()
                val enabledComponent = ComponentName.unflattenFromString(componentNameString)
                if (enabledComponent != null && enabledComponent == expectedComponent) {
                    return true
                }
            }
            return false
        }

        fun openAccessibilitySettings(context: Context) {
            val intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            runCatching { context.startActivity(intent) }
        }

        /**
         * 优先通过无障碍 GLOBAL_ACTION_HOME 执行原生退回桌面动作，同时以 HOME Intent 兜底保证 100% 退回桌面
         */
        fun performHomeOrFallback(context: Context): Boolean {
            val performedViaA11y = instanceRef?.get()?.performGlobalAction(GLOBAL_ACTION_HOME) == true
            if (!performedViaA11y) {
                val homeIntent = Intent(Intent.ACTION_MAIN).apply {
                    addCategory(Intent.CATEGORY_HOME)
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK
                }
                runCatching { context.startActivity(homeIntent) }
            }
            return performedViaA11y
        }
    }
}
