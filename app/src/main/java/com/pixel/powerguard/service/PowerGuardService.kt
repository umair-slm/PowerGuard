package com.pixel.powerguard.service

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.pixel.powerguard.auth.AuthActivity
import com.pixel.powerguard.detection.DetectionRulesRepository
import com.pixel.powerguard.detection.PowerMenuMatcher
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import javax.inject.Inject

/**
 * The accessibility service that watches SystemUI for the power menu.
 *
 * Detection strategy (two layers, both cheap):
 *
 *  1. TYPE_WINDOW_STATE_CHANGED from com.android.systemui: compare the window
 *     title/class name against known power-dialog identifiers (score +3).
 *  2. TYPE_WINDOW_CONTENT_CHANGED from SystemUI: walk the active window's
 *     node tree (bounded to 120 nodes / 3 ms) collecting text and
 *     contentDescription, and score them against localized keywords.
 *
 * On a match we immediately performGlobalAction(GLOBAL_ACTION_BACK) (HOME as
 * fallback when BACK did not close the menu) and launch AuthActivity.
 *
 * Privacy: events from any other package are dropped before any content is
 * read. Nothing leaves the process; the app has no INTERNET permission.
 */
@AndroidEntryPoint
class PowerGuardService : AccessibilityService() {

    @Inject lateinit var coordinator: GuardCoordinator
    @Inject lateinit var rulesRepository: DetectionRulesRepository
    @Inject lateinit var guardState: GuardState

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    /** Debounce: after a dismissal we ignore SystemUI events briefly so the
     *  menu's own close animation cannot re-trigger detection. */
    private var suppressUntilMillis = 0L

    override fun onServiceConnected() {
        super.onServiceConnected()
        guardState.markServiceStarted()
        rulesRepository.ensureLoaded()
    }

    override fun onDestroy() {
        guardState.markServiceStopped()
        serviceScope.cancel()
        super.onDestroy()
    }

    override fun onInterrupt() {
        // Nothing interruptible here; required override.
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        event ?: return
        val pkg = event.packageName?.toString() ?: return

        // Privacy filter: read nothing unless the event is from SystemUI.
        if (!rulesRepository.current().packages.any { it.equals(pkg, ignoreCase = true) }) return
        if (System.currentTimeMillis() < suppressUntilMillis) return

        when (event.eventType) {
            AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED -> {
                val title = event.className?.toString() ?: ""
                val matcher = PowerMenuMatcher(rulesRepository.current())
                if (matcher.isRelevantPackage(pkg)) {
                    val nodeTexts = collectNodeTexts(rootInActiveWindow)
                    val result = matcher.matchWindow(pkg, title, nodeTexts)
                    handleMatch(result.isMatch, buildDetail(pkg, title, result.score))
                }
            }
            AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED -> {
                // Content changed inside an already-open SystemUI window:
                // only re-check when we have not just dismissed a menu.
                val source = event.source ?: rootInActiveWindow ?: return
                val nodeTexts = collectNodeTexts(source)
                val matcher = PowerMenuMatcher(rulesRepository.current())
                val result = matcher.matchTexts(nodeTexts)
                if (result.isMatch) {
                    handleMatch(true, buildDetail(pkg, "content", result.score))
                }
            }
        }
    }

    /** Runs the coordinator decision and performs the dismiss + challenge. */
    private fun handleMatch(isMatch: Boolean, detail: String) {
        // runBlocking with a tiny timeout would be ideal, but the coordinator
        // only does a DataStore read; on the service thread this is fast and
        // rare (power menu opens). Keep it simple and bounded.
        val action = runBlocking { coordinator.onPowerMenuEvent(isMatch, detail) }
        when (action) {
            GuardCoordinator.Action.None -> Unit
            GuardCoordinator.Action.Allow -> Unit // inside grace window
            GuardCoordinator.Action.DismissAndChallenge -> {
                suppressUntilMillis = System.currentTimeMillis() + SUPPRESS_MS
                dismissPowerMenu()
                launchChallenge()
            }
        }
    }

    /**
     * Dismisses the power menu. BACK usually closes the global actions
     * dialog; if the dialog still looks open (we re-check the root window),
     * fall back to HOME, which also leaves the lock screen intact.
     */
    private fun dismissPowerMenu() {
        val backOk = performGlobalAction(GLOBAL_ACTION_BACK)
        val stillPowerMenu = runCatching {
            val root = rootInActiveWindow ?: return@runCatching false
            val texts = collectNodeTexts(root)
            PowerMenuMatcher(rulesRepository.current()).matchTexts(texts).isMatch
        }.getOrDefault(false)
        if (!backOk || stillPowerMenu) {
            performGlobalAction(GLOBAL_ACTION_HOME)
        }
    }

    /** Brings up the full-screen PIN challenge over the lock screen. */
    private fun launchChallenge() {
        guardState.challengeActive = true
        val intent = Intent(this, AuthActivity::class.java).apply {
            addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_CLEAR_TASK or
                    Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS or
                    Intent.FLAG_ACTIVITY_NO_ANIMATION,
            )
        }
        runCatching { startActivity(intent) }
            .onFailure {
                guardState.challengeActive = false
                serviceScope.launch {
                    // record the failure so the dashboard shows it
                    coordinator.onAuthCancelled(serviceScope)
                }
            }
    }

    /**
     * Collects text + contentDescription from a node tree, breadth-first,
     * bounded so a pathological tree can never stall the service thread.
     */
    private fun collectNodeTexts(root: AccessibilityNodeInfo?): List<String> {
        if (root == null) return emptyList()
        val out = ArrayList<String>(32)
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.add(root)
        var visited = 0
        val deadline = System.currentTimeMillis() + 3 // ms budget
        while (queue.isNotEmpty() && visited < MAX_NODES) {
            if (visited % 16 == 0 && System.currentTimeMillis() > deadline) break
            val node = queue.removeFirst()
            visited++
            val t = node.text?.toString()
            val d = node.contentDescription?.toString()
            if (t != null) out.add(t)
            if (d != null && d != t) out.add(d)
            for (i in 0 until node.childCount) {
                node.getChild(i)?.let { queue.add(it) }
            }
        }
        return out
    }

    private fun buildDetail(pkg: String, title: String, score: Int): String =
        "pkg=$pkg title=$title score=$score"

    companion object {
        private const val MAX_NODES = 120
        private const val SUPPRESS_MS = 800L
    }
}
