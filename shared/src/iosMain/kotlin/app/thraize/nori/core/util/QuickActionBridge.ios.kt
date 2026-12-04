package app.thraize.nori.core.util

import kotlinx.cinterop.ExperimentalForeignApi
import platform.Foundation.NSNotificationCenter
import platform.Foundation.NSOperationQueue
import platform.Foundation.NSUserDefaults

/**
 * Receives quick actions (home-screen shortcuts) and notification taps from Swift. A cold launch is
 * queued in UserDefaults before Compose exists; a running app posts a NotificationCenter event.
 */
@OptIn(ExperimentalForeignApi::class)
fun startQuickActionBridge() {
    val defaults = NSUserDefaults.standardUserDefaults

    fun clearPending() = listOf(PENDING_KIND, PENDING_MANGA, PENDING_CHAPTER).forEach { defaults.removeObjectForKey(it) }

    // A cold launch: Swift stored the action before Compose existed.
    val pending = defaults.stringForKey(PENDING_KIND)
    if (pending != null) {
        QuickActions.kind(pending)?.let { kind ->
            QuickActions.offer(
                QuickAction(
                    kind = kind,
                    mangaId = defaults.stringForKey(PENDING_MANGA),
                    chapterId = defaults.stringForKey(PENDING_CHAPTER),
                ),
            )
        }
        clearPending()
    }

    NSNotificationCenter.defaultCenter.addObserverForName(
        name = EVENT,
        `object` = null,
        queue = NSOperationQueue.mainQueue,
    ) { note ->
        val info = note?.userInfo ?: return@addObserverForName
        // Swift also persisted this action for cold launches; the app is running, so it is handled here.
        clearPending()
        val raw = info[KIND] as? String ?: return@addObserverForName
        val kind = QuickActions.kind(raw) ?: return@addObserverForName
        QuickActions.offer(
            QuickAction(
                kind = kind,
                mangaId = info[MANGA] as? String,
                chapterId = info[CHAPTER] as? String,
            ),
        )
    }
}

private const val EVENT = "NoriQuickAction"

// Where Swift parks an action for a cold launch (see QuickActionBridge.deliver in Platform.swift).
private const val PENDING_KIND = "nori.pendingKind"
private const val PENDING_MANGA = "nori.pendingMangaId"
private const val PENDING_CHAPTER = "nori.pendingChapterId"

// Keys of the in-process notification's userInfo.
private const val KIND = "kind"
private const val MANGA = "mangaId"
private const val CHAPTER = "chapterId"
