/*
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

import org.gradle.api.DefaultTask
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.CacheableTask
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputFiles
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction

/**
 * Generates resources overriding every string which mentions the name of the upstream app.
 */
@CacheableTask
abstract class RebrandStringsTask : DefaultTask() {
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val inputFiles: ConfigurableFileCollection

    @get:Input
    abstract val appName: Property<String>

    @get:OutputDirectory
    abstract val outputDirectory: DirectoryProperty

    @TaskAction
    fun rebrand() {
        val output = outputDirectory.get().asFile
        output.deleteRecursively()
        inputFiles.forEach { file ->
            val strings = STRING_REGEX.findAll(file.readText())
                .filter { UPSTREAM_NAME in it.value && it.groupValues[1] !in ABOUT_UPSTREAM }
                .map { it.value.replace(UPSTREAM_NAME, appName.get()) }
                .toList()
            if (strings.isNotEmpty()) {
                val directory = output.resolve(file.parentFile.name).apply { mkdirs() }
                directory.resolve("rebranded_strings.xml").writeText(
                    strings.joinToString("\n", "<resources>\n", "\n</resources>\n")
                )
            }
        }
    }

    private companion object {
        const val UPSTREAM_NAME = "NewPipe"
        val STRING_REGEX =
            Regex("<string name=\"([^\"]+)\"[^>]*>.*?</string>", RegexOption.DOT_MATCHES_ALL)

        // These are really about the NewPipe project, its website or its old versions
        val ABOUT_UPSTREAM = setOf(
            "donation_encouragement",
            "website_encouragement",
            "privacy_policy_title",
            "privacy_policy_encouragement",
            "start_accept_privacy_policy",
            "app_license_title",
            "app_license",
            "import_settings_vulnerable_format",
            "api23_requirement_dialog_title",
            "api23_requirement_dialog_message"
        )
    }
}
