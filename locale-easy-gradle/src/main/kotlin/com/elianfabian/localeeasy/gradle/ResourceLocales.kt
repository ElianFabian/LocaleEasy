// This file runs on the Gradle JVM, where Android API levels do not apply.
@file:Suppress("NewApi")

package com.elianfabian.localeeasy.gradle

import org.gradle.api.GradleException
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.util.IllformedLocaleException
import java.util.Locale
import java.util.Properties
import javax.xml.stream.XMLInputFactory
import javax.xml.stream.XMLStreamConstants
import javax.xml.stream.XMLStreamException

internal object ResourceLocales {
	// AAPT reserves bare "car" for the UI mode. Its locale spelling is "b+car".
	private val localeQualifier = Regex(
		"^values-(?:mcc[0-9]{3}-)?(?:mnc[0-9]{1,3}-)?(b\\+[a-z0-9+]+|(?!car(?:-|$))[a-z]{2,3}(?:-r[a-z]{2})?)(?:-|$)",
	)

	fun discover(roots: Collection<File>, defaultLanguage: String): List<String> {
		val locales = sortedSetOf<String>()
		for (root in roots) {
			val valuesDirectories = root.listFiles { file -> file.isDirectory && file.name.startsWith("values-") }
				?: continue
			for (directory in valuesDirectories) {
				val tag = languageTag(directory.name) ?: continue
				if (hasTextResources(directory)) locales.add(tag)
			}
		}
		locales.remove(defaultLanguage)
		return listOf(defaultLanguage) + locales
	}

	fun validateDefaultLanguage(value: String): String =
		canonicalLanguageTag(value) ?: throw GradleException(
			"Set unqualifiedResLocale in res/resources.properties or " +
				"localeEasyLocales.defaultLanguage to a BCP 47 tag such as en or pt-BR.",
		)

	fun readDefaultLanguage(roots: List<File>): String {
		for (root in roots) {
			val file = root.resolve("resources.properties")
			if (!file.isFile) continue
			val properties = Properties()
			try {
				Files.newBufferedReader(file.toPath()).use { properties.load(it) }
			}
			catch (error: IOException) {
				throw GradleException("Unable to read $file", error)
			}
			properties.getProperty("unqualifiedResLocale")?.let { return it.trim { char -> char <= ' ' } }
		}
		return ""
	}

	private fun hasTextResources(directory: File): Boolean {
		val files = directory.listFiles { file -> file.isFile && file.name.endsWith(".xml") } ?: return false
		val factory = XMLInputFactory.newDefaultFactory().apply {
			setProperty(XMLInputFactory.SUPPORT_DTD, false)
			setProperty(XMLInputFactory.IS_SUPPORTING_EXTERNAL_ENTITIES, false)
		}
		return files.any { containsTextResource(factory, it) }
	}

	private fun containsTextResource(factory: XMLInputFactory, file: File): Boolean {
		try {
			Files.newInputStream(file.toPath()).use { stream ->
				val xml = factory.createXMLStreamReader(stream)
				try {
					var depth = 0
					while (xml.hasNext()) {
						when (xml.next()) {
							XMLStreamConstants.START_ELEMENT -> {
								depth++
								if (depth == 2) {
									val type = if (xml.localName == "item") xml.getAttributeValue(null, "type")
									else xml.localName
									when (type) {
										"string", "plurals", "string-array" -> return true
									}
								}
							}
							XMLStreamConstants.END_ELEMENT -> depth--
						}
					}
					return false
				}
				finally {
					xml.close()
				}
			}
		}
		catch (error: IOException) {
			throw GradleException("Unable to inspect locale resources in $file", error)
		}
		catch (error: XMLStreamException) {
			throw GradleException("Unable to inspect locale resources in $file", error)
		}
	}

	private fun languageTag(directory: String): String? {
		val qualifier = localeQualifier.find(directory.lowercase(Locale.ROOT))?.groupValues?.get(1) ?: return null
		val tag = if (qualifier.startsWith("b+")) qualifier.substring(2).replace('+', '-')
		else qualifier.replace("-r", "-")
		return canonicalLanguageTag(tag)
	}

	private fun canonicalLanguageTag(tag: String): String? {
		val locale = try {
			Locale.Builder().setLanguageTag(tag).build()
		}
		catch (_: IllformedLocaleException) {
			return null
		}
		return locale.takeUnless { it.language.isEmpty() }?.toLanguageTag()
	}
}
