package com.friday.assistant.actions

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build

data class AppLaunchResult(
    val launched: Boolean,
    val message: String
)

/**
 * Finds and launches any installed launchable app by spoken name.
 */
object AppLauncher {

    fun openAppByName(context: Context, rawName: String): AppLaunchResult {
        val query = rawName.trim().lowercase()
        if (query.isEmpty()) {
            return AppLaunchResult(false, "Tell me which app you want to open.")
        }

        val pm = context.packageManager
        val mainIntent = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
        }

        val resolveInfos = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.queryIntentActivities(mainIntent, PackageManager.ResolveInfoFlags.of(0L))
        } else {
            @Suppress("DEPRECATION")
            pm.queryIntentActivities(mainIntent, 0)
        }

        data class Candidate(
            val label: String,
            val packageName: String,
            val score: Int
        )

        val candidates = resolveInfos.mapNotNull { info ->
            val pkg = info.activityInfo?.packageName ?: return@mapNotNull null
            if (pkg == context.packageName) return@mapNotNull null
            val label = info.loadLabel(pm)?.toString()?.trim().orEmpty()
            if (label.isEmpty()) return@mapNotNull null

            val normalized = label.lowercase()
            val score = when {
                normalized == query -> 100
                normalized.startsWith(query) -> 80
                normalized.contains(query) -> 60
                query.contains(normalized) -> 50
                else -> tokenOverlapScore(query, normalized)
            }
            if (score > 0) Candidate(label, pkg, score) else null
        }

        val best = candidates.maxByOrNull { it.score }
            ?: return AppLaunchResult(false, "I couldn't find an installed app named \"$rawName\".")

        val launchIntent = pm.getLaunchIntentForPackage(best.packageName)?.apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        } ?: return AppLaunchResult(false, "Found ${best.label}, but it cannot be launched directly.")

        return try {
            context.startActivity(launchIntent)
            AppLaunchResult(true, "Opening ${best.label}.")
        } catch (e: Exception) {
            AppLaunchResult(false, "Failed to open ${best.label}: ${e.message ?: "unknown error"}.")
        }
    }

    private fun tokenOverlapScore(query: String, label: String): Int {
        val qTokens = query.split(Regex("\\s+")).filter { it.length > 1 }.toSet()
        val lTokens = label.split(Regex("\\s+")).filter { it.length > 1 }.toSet()
        if (qTokens.isEmpty() || lTokens.isEmpty()) return 0
        val overlap = qTokens.intersect(lTokens).size
        return if (overlap > 0) overlap * 25 else 0
    }
}
