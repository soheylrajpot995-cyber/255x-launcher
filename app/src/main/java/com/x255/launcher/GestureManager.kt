package com.x255.launcher

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.os.Build
import android.view.accessibility.AccessibilityEvent

/**
 * Performs the system actions that Android only offers to accessibility services.
 * It does not read the screen or receive anything about other apps.
 */
class ActionService : AccessibilityService() {
    override fun onServiceConnected() { instance = this }
    override fun onUnbind(intent: Intent?): Boolean { instance = null; return false }
    override fun onDestroy() { instance = null; super.onDestroy() }
    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}
    override fun onInterrupt() {}

    companion object {
        @Volatile var instance: ActionService? = null
            private set

        fun supported(type: ActionType) = type != ActionType.LOCK || Build.VERSION.SDK_INT >= 28

        /** False when the service is off or the system refused. */
        fun perform(type: ActionType): Boolean {
            val service = instance ?: return false
            val action = when (type) {
                ActionType.NOTIFICATIONS -> GLOBAL_ACTION_NOTIFICATIONS
                ActionType.QUICK_SETTINGS -> GLOBAL_ACTION_QUICK_SETTINGS
                ActionType.RECENTS -> GLOBAL_ACTION_RECENTS
                ActionType.LOCK -> if (Build.VERSION.SDK_INT >= 28) GLOBAL_ACTION_LOCK_SCREEN else return false
                else -> return false
            }
            return service.performGlobalAction(action)
        }
    }
}

/** Turns an assigned action into a launcher call. */
class GestureManager(
    private val openDrawer: (search: Boolean) -> Unit,
    private val openRoute: (String) -> Unit,
    private val openApp: (String) -> Unit,
    private val openFolder: (String) -> Unit,
    private val needsAccess: (ActionType) -> Unit,
    private val openMode: (LauncherMode) -> Unit,
    private val openHomeFolder: (String) -> Unit
) {
    fun perform(action: GestureAction) {
        when (action.type) {
            ActionType.DRAWER -> openDrawer(false)
            ActionType.SEARCH -> openDrawer(true)
            ActionType.SETTINGS -> openRoute("main")
            ActionType.WALLPAPER -> openRoute("wallpaper")
            ActionType.PRODUCTIVITY -> openMode(LauncherMode.PRODUCTIVITY)
            ActionType.MINIMAL -> openMode(LauncherMode.MINIMAL)
            ActionType.APP -> openApp(action.argument)
            ActionType.FOLDER -> openFolder(action.argument)
            ActionType.HOME_FOLDER -> openHomeFolder(action.argument)
            ActionType.NOTIFICATIONS, ActionType.QUICK_SETTINGS, ActionType.RECENTS, ActionType.LOCK ->
                if (!ActionService.perform(action.type)) needsAccess(action.type)
            // handled by the home screen itself
            ActionType.NONE, ActionType.OPEN_ITEM, ActionType.EDIT_ITEM, ActionType.ADD_ITEM,
            ActionType.CLOSE_FOLDER, ActionType.EDIT_MODE -> {}
        }
    }
}
