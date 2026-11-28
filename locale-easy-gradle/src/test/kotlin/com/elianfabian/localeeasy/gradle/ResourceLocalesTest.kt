// This file runs on the Gradle JVM, where Android API levels do not apply.
@file:Suppress("NewApi")

package com.elianfabian.localeeasy.gradle

import org.gradle.api.GradleException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.nio.file.Files

class ResourceLocalesTest {
	@get:Rule
	val temporaryFolder = TemporaryFolder()

	@Test
	fun discoversLanguagesAcrossVariantSourceDirectories() {
		val main = temporaryFolder.newFolder("main")
		val debug = temporaryFolder.newFolder("debug")
		for (directory in listOf(
			"values", "values-fil", "values-fr", "values-fr-rca-night", "values-b+zh+Hant+TW",
			"values-mcc310-mnc004-es-rUS", "values-night", "values-car", "values-v31", "values-en",
		)) {
			addValuesFile(main, directory)
		}
		addValuesFile(debug, "values-fr")
		addValuesFile(debug, "values-b+pt+BR")
		Files.createDirectory(debug.toPath().resolve("values-it"))
		val colors = Files.createDirectory(debug.toPath().resolve("values-de"))
		Files.writeString(colors.resolve("colors.xml"), "<resources><color name=\"accent\">#ffffff</color></resources>")

		assertEquals(
			listOf("en", "es-US", "fil", "fr", "fr-CA", "pt-BR", "zh-Hant-TW"),
			ResourceLocales.discover(listOf(main, debug), "en"),
		)
		assertEquals(
			listOf("en", "es-US", "fil", "fr", "fr-CA", "zh-Hant-TW"),
			ResourceLocales.discover(listOf(main), "en"),
		)
	}

	@Test
	fun canonicalizesAndValidatesTheDeclaredDefaultLanguage() {
		assertEquals("pt-BR", ResourceLocales.validateDefaultLanguage("pt-br"))
		for (invalid in listOf("", "und", "pt_BR", "en-!")) {
			assertThrows(GradleException::class.java) { ResourceLocales.validateDefaultLanguage(invalid) }
		}
	}

	@Test
	fun discoversLegacyAliasesScriptsAndNumericRegions() {
		val resources = temporaryFolder.newFolder("localeQualifiers")
		for (qualifier in listOf(
			"values-iw", "values-he", "values-in", "values-id",
			"values-ji", "values-yi", "values-b+sr+Latn+RS", "values-b+es+419",
		)) {
			addValuesFile(resources, qualifier)
		}

		assertEquals(
			listOf("en", "es-419", "he", "id", "sr-Latn-RS", "yi"),
			ResourceLocales.discover(listOf(resources), "en"),
		)
	}

	private fun addValuesFile(root: File, qualifier: String) {
		val directory = Files.createDirectory(root.toPath().resolve(qualifier))
		Files.writeString(directory.resolve("strings.xml"), "<resources><string name=\"label\">Label</string></resources>")
	}
}
