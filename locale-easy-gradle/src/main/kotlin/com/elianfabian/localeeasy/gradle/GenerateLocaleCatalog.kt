// This file runs on the Gradle JVM, where Android API levels do not apply.
@file:Suppress("NewApi")

package com.elianfabian.localeeasy.gradle

import org.gradle.api.DefaultTask
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.provider.ListProperty
import org.gradle.api.tasks.CacheableTask
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.TaskAction
import java.nio.file.Files

@CacheableTask
abstract class GenerateLocaleCatalog : DefaultTask() {
	@get:Input
	abstract val languageTags: ListProperty<String>

	@get:OutputDirectory
	abstract val outputDirectory: DirectoryProperty

	@TaskAction
	fun generate() {
		val tags = languageTags.get()
		val xml = buildString {
			appendLine("<?xml version=\"1.0\" encoding=\"utf-8\"?>")
			appendLine("<locale-catalog defaultLocale=\"${tags.first()}\">")
			for (tag in tags.drop(1)) {
				appendLine("    <locale tag=\"$tag\" />")
			}
			appendLine("</locale-catalog>")
		}

		val directory = outputDirectory.get().asFile.toPath().resolve("xml")
		Files.createDirectories(directory)
		Files.writeString(directory.resolve("locale_easy_catalog.xml"), xml)
	}
}
