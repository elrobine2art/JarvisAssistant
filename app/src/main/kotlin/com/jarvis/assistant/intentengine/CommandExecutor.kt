package com.jarvis.assistant.intentengine

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.util.Log
import com.jarvis.assistant.accessibility.JarvisAccessibilityService
import com.jarvis.assistant.network.LlmApiClient
import com.jarvis.assistant.network.LlmResult

/** Outcome of executing a single [Command], for display in the on-screen transcript log. */
data class ExecutionResult(
    val success: Boolean,
    val message: String
)

/**
 * Executes a parsed [Command] against the real system: launching apps via [Context]/
 * [android.content.pm.PackageManager], and clicking/tapping via [JarvisAccessibilityService].
 */
class CommandExecutor(
    private val appContext: Context,
    private val llmApiClient: LlmApiClient = LlmApiClient()
) {
    private val tag = "CommandExecutor"

    suspend fun execute(command: Command): ExecutionResult = when (command) {
        is Command.OpenApp -> openApp(command.appName)
        is Command.ClickElement -> clickElement(command.label)
        is Command.TapCoordinates -> tap(command.x, command.y)
        Command.GoBack -> performGlobalAction(JarvisAccessibilityService.instance?.let {
            android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK
        })
        Command.GoHome -> performGlobalAction(JarvisAccessibilityService.instance?.let {
            android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_HOME
        })
        is Command.NeedsDeepReasoning -> deepReason(command.rawText)
        is Command.Unknown -> ExecutionResult(false, "Didn't understand: \"${command.rawText}\"")
    }

    // ---------------------------------------------------------------------

    private fun openApp(appName: String): ExecutionResult {
        val pm = appContext.packageManager
        val installedApps: List<ApplicationInfo> = try {
            pm.getInstalledApplications(0)
        } catch (e: SecurityException) {
            Log.e(tag, "getInstalledApplications failed: ${e.message}")
            emptyList()
        }

        val needle = appName.trim().lowercase()

        // 1) Exact label match, 2) best "contains" match — lets "open settings" work even
        // if the visible label is "Settings" and "open play store" match "Google Play Store".
        val exact = installedApps.firstOrNull { pm.getApplicationLabel(it).toString().equals(appName, ignoreCase = true) }
        val partial = exact ?: installedApps
            .filter { pm.getApplicationLabel(it).toString().lowercase().contains(needle) }
            .minByOrNull { pm.getApplicationLabel(it).toString().length }

        val target = partial ?: run {
            // Fall back to a couple of well-known system app package names in case
            // getInstalledApplications() was filtered by package visibility rules.
            KNOWN_PACKAGE_ALIASES[needle]?.let { pkg ->
                try {
                    pm.getApplicationInfo(pkg, 0)
                } catch (e: android.content.pm.PackageManager.NameNotFoundException) {
                    null
                }
            }
        }

        if (target == null) {
            return ExecutionResult(false, "No app matching \"$appName\" found")
        }

        val launchIntent = pm.getLaunchIntentForPackage(target.packageName)
            ?: return ExecutionResult(false, "\"$appName\" has no launchable activity")

        launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        appContext.startActivity(launchIntent)
        return ExecutionResult(true, "Launched ${pm.getApplicationLabel(target)}")
    }

    private fun clickElement(label: String): ExecutionResult {
        val service = JarvisAccessibilityService.instance
            ?: return ExecutionResult(false, "Accessibility service not enabled — enable it in Settings")

        val clicked = service.clickElementWithText(label)
        return if (clicked) {
            ExecutionResult(true, "Clicked \"$label\"")
        } else {
            ExecutionResult(false, "Couldn't find a clickable element matching \"$label\"")
        }
    }

    private fun tap(x: Float, y: Float): ExecutionResult {
        val service = JarvisAccessibilityService.instance
            ?: return ExecutionResult(false, "Accessibility service not enabled — enable it in Settings")

        service.tapCoordinates(x, y)
        return ExecutionResult(true, "Tapped ($x, $y)")
    }

    private fun performGlobalAction(actionOrNull: Int?): ExecutionResult {
        val service = JarvisAccessibilityService.instance
            ?: return ExecutionResult(false, "Accessibility service not enabled — enable it in Settings")
        val action = actionOrNull ?: return ExecutionResult(false, "Unsupported global action")
        val ok = service.performGlobalAction(action)
        return ExecutionResult(ok, if (ok) "Performed global action" else "Global action failed")
    }

    /**
     * Placeholder path for anything the local RegEx parser couldn't classify. Once
     * [LlmApiClient.configure] has been called with a real key, this will forward the
     * utterance (plus, in a fuller implementation, a snapshot of the current screen's
     * accessibility tree) to Gemini/Claude and execute whatever it comes back with.
     */
    private suspend fun deepReason(rawText: String): ExecutionResult {
        if (!llmApiClient.isConfigured()) {
            return ExecutionResult(
                false,
                "Didn't understand \"$rawText\" (no local match, and LLM fallback isn't configured yet)"
            )
        }

        return when (val result = llmApiClient.reasonAboutScreen(rawText, screenContext = "")) {
            is LlmResult.Success -> ExecutionResult(true, "LLM suggested: ${result.text}")
            is LlmResult.Failure -> ExecutionResult(false, result.message)
        }
    }

    companion object {
        /** Common voice-friendly names that don't always match an installed app's label. */
        private val KNOWN_PACKAGE_ALIASES = mapOf(
            "settings" to "com.android.settings",
            "phone" to "com.android.dialer",
            "dialer" to "com.android.dialer",
            "camera" to "com.android.camera",
            "messages" to "com.google.android.apps.messaging",
            "chrome" to "com.android.chrome",
            "play store" to "com.android.vending",
            "gmail" to "com.google.android.gm"
        )
    }
}
