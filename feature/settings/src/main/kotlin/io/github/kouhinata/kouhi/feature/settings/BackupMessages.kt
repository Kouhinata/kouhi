package io.github.kouhinata.kouhi.feature.settings

import android.content.res.Resources
import androidx.annotation.StringRes

/**
 * UI text produced outside composables as either a literal detail (file names, system
 * messages, versions) or a string resource with nested parts resolved when shown (T-109).
 */
sealed interface BackupText {
    data class Plain(val value: String) : BackupText

    data class Res(
        @StringRes val id: Int,
        val args: List<BackupText> = emptyList(),
    ) : BackupText
}

internal fun backupRes(@StringRes id: Int, vararg args: BackupText): BackupText =
    BackupText.Res(id, args.toList())

/**
 * Resolves nested resource ids through [getString] so plain JVM tests can check the
 * template without an Android Resources instance.
 */
internal fun BackupText.resolveText(
    getString: (id: Int, args: Array<out Any>) -> String,
): String = when (this) {
    is BackupText.Plain -> value
    is BackupText.Res -> {
        val resolved = args.map { it.resolveText(getString) }.toTypedArray()
        getString(id, resolved)
    }
}

internal fun BackupText.resolve(resources: Resources): String =
    resolveText { id, args ->
        if (args.isEmpty()) {
            resources.getString(id)
        } else {
            @Suppress("SpreadOperator")
            resources.getString(id, *args)
        }
    }
