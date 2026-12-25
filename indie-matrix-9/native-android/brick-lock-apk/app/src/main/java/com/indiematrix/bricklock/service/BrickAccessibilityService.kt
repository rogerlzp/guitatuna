package com.indiematrix.bricklock.service

import android.accessibilityservice.AccessibilityService
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.text.TextUtils
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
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
        lastObservedForegroundPackage = foregroundPkg

        // 1. 检查当前是否处于落锁状态（含定时锁到期自动释放）
        if (!BrickLockRepository.isLockedNow(this)) return

        // 2. 若正在 10 分钟「歇口气」暂缓中，暂不拦截；到点自动续锁
        if (BrickLockRepository.isPausedNow(this)) return

        // 3. 拦截「去系统设置/OEM安全中心关无障碍或强停」冲动逃逸（3 秒冷静页 + 90 秒宽限期，绝不死锁用户）
        if (isPotentialEscapePackage(foregroundPkg) &&
            !BrickLockRepository.isInSettingsGraceWindow()
        ) {
            val cls = event.className?.toString().orEmpty()
            val eventTexts = collectEscapeTexts(event)
            if (isAccessibilityEscapeSurface(foregroundPkg, cls, eventTexts)) {
                val now = System.currentTimeMillis()
                if (foregroundPkg == lastInterceptedPkg && (now - lastInterceptTimeMs) < 1200L) {
                    return
                }
                lastInterceptedPkg = foregroundPkg
                lastInterceptTimeMs = now
                MechanicalFeedback.playInterceptWarning(this)
                val frictionIntent = Intent(this, LockInterceptActivity::class.java).apply {
                    addFlags(
                        Intent.FLAG_ACTIVITY_NEW_TASK or
                            Intent.FLAG_ACTIVITY_CLEAR_TOP or
                            Intent.FLAG_ACTIVITY_SINGLE_TOP or
                            Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS
                    )
                    putExtra(LockInterceptActivity.EXTRA_BLOCKED_PACKAGE, foregroundPkg)
                    putExtra(LockInterceptActivity.EXTRA_BLOCKED_APP_NAME, "系统无障碍设置")
                    putExtra(LockInterceptActivity.EXTRA_INTERCEPT_MODE, LockInterceptActivity.MODE_A11Y_FRICTION)
                }
                runCatching { startActivity(frictionIntent) }
                return
            }
        }

        // 4. 排除自身、系统UI、电话拨号/紧急呼叫、输入法与系统桌面
        if (isSystemSafeWhitelisted(foregroundPkg)) return

        val state = BrickLockRepository.state.value
        if (foregroundPkg !in state.blockedPackages) return

        // 5. 900ms 防抖保护，避免窗口动画连续派发重复拉起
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

        // 6. 拉起铸铁保险柜 3 秒冷静摩擦拦截页
        val interceptIntent = Intent(this, LockInterceptActivity::class.java).apply {
            addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP or
                    Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS
            )
            putExtra(LockInterceptActivity.EXTRA_BLOCKED_PACKAGE, foregroundPkg)
            putExtra(LockInterceptActivity.EXTRA_BLOCKED_APP_NAME, appLabel)
            putExtra(LockInterceptActivity.EXTRA_INTERCEPT_MODE, LockInterceptActivity.MODE_APP_BLOCKED)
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

    private fun collectEscapeTexts(event: AccessibilityEvent): List<String> {
        val out = mutableListOf<String>()
        event.text.forEach { cs ->
            val s = cs?.toString()?.trim().orEmpty()
            if (s.isNotEmpty()) out.add(s)
        }
        event.contentDescription?.toString()?.trim()?.takeIf { it.isNotEmpty() }?.let { out.add(it) }
        val root = runCatching { rootInActiveWindow }.getOrNull() ?: return out
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.add(root)
        var visited = 0
        while (queue.isNotEmpty() && visited < 24) {
            val node = queue.removeFirst()
            visited++
            node.text?.toString()?.trim()?.takeIf { it.isNotEmpty() }?.let { out.add(it) }
            node.contentDescription?.toString()?.trim()?.takeIf { it.isNotEmpty() }?.let { out.add(it) }
            val count = node.childCount
            for (i in 0 until count) {
                if (queue.size >= 48) break
                node.getChild(i)?.let { queue.add(it) }
            }
        }
        return out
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

        private val OEM_GUARD_PACKAGES = setOf(
            "com.miui.securitycenter",
            "com.huawei.systemmanager",
            "com.hihonor.systemmanager",
            "com.coloros.safecenter",
            "com.oplus.safecenter",
            "com.iqoo.secure",
            "com.vivo.permissionmanager",
            "com.samsung.accessibility",
            "com.samsung.android.lool",
            "com.android.packageinstaller",
            "com.google.android.packageinstaller"
        )

        private val ESCAPE_CLASS_KEYWORDS = listOf(
            "Accessibility",
            "ToggleAccessibilityService",
            "InstalledAppDetails",
            "ApplicationsDetails",
            "ManageApplications",
            "AppInfo",
            "ForceStop",
            "DeviceAdmin"
        )

        private val GENERIC_CLASS_NAMES = setOf(
            "",
            "SubSettings",
            "FrameLayout",
            "LinearLayout",
            "RecyclerView",
            "Dialog",
            "AlertDialog",
            "ListView"
        )

        @Volatile
        var lastObservedForegroundPackage: String = ""

        @Volatile
        private var instanceRef: WeakReference<BrickAccessibilityService>? = null

        fun isPotentialEscapePackage(pkg: String): Boolean {
            return pkg.contains("settings", ignoreCase = true) || pkg in OEM_GUARD_PACKAGES
        }

        fun isAccessibilityEscapeSurface(
            pkg: String,
            cls: String,
            eventTexts: List<String>,
            appDisplayName: String = "BrickLock"
        ): Boolean {
            if (!isPotentialEscapePackage(pkg)) return false
            if (ESCAPE_CLASS_KEYWORDS.any { cls.contains(it, ignoreCase = true) }) {
                return true
            }
            val simpleCls = cls.substringAfterLast('.')
            val isGeneric = simpleCls.isBlank() || GENERIC_CLASS_NAMES.any {
                it.equals(simpleCls, ignoreCase = true)
            }
            if (!isGeneric) return false
            val textKeywords = listOf("无障碍", "Accessibility", appDisplayName, "强行停止", "Force stop", "卸载")
            return eventTexts.any { txt ->
                textKeywords.any { kw -> txt.contains(kw, ignoreCase = true) }
            }
        }

        fun recheckForegroundAfterBreatherExpiry(context: Context) {
            if (!BrickLockRepository.isLockedNow(context)) return
            if (BrickLockRepository.isPausedNow(context)) return
            val activePkg = runCatching {
                instanceRef?.get()?.rootInActiveWindow?.packageName?.toString()
            }.getOrNull()?.takeIf { it.isNotBlank() }
                ?: lastObservedForegroundPackage.takeIf { it.isNotBlank() }
                ?: return
            val state = BrickLockRepository.state.value
            if (activePkg !in state.blockedPackages) return
            val appLabel = UsageStatsScanner.resolveAppLabel(context, activePkg)
            BrickLockRepository.recordInterception(context, appLabel)
            MechanicalFeedback.playInterceptWarning(context)
            BrickAppWidgetProvider.updateAllWidgets(context)
            val interceptIntent = Intent(context, LockInterceptActivity::class.java).apply {
                addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_CLEAR_TOP or
                        Intent.FLAG_ACTIVITY_SINGLE_TOP or
                        Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS
                )
                putExtra(LockInterceptActivity.EXTRA_BLOCKED_PACKAGE, activePkg)
                putExtra(LockInterceptActivity.EXTRA_BLOCKED_APP_NAME, appLabel)
                putExtra(LockInterceptActivity.EXTRA_INTERCEPT_MODE, LockInterceptActivity.MODE_APP_BLOCKED)
            }
            runCatching { context.startActivity(interceptIntent) }
        }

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
