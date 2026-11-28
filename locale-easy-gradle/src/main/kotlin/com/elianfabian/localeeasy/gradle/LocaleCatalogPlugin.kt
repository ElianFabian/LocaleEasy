package com.elianfabian.localeeasy.gradle

import com.android.build.api.artifact.ScopedArtifact
import com.android.build.api.dsl.ApplicationExtension
import com.android.build.api.instrumentation.InstrumentationScope
import com.android.build.api.variant.ApplicationAndroidComponentsExtension
import com.android.build.api.variant.ApplicationVariant
import com.android.build.api.variant.BuildConfigField
import com.android.build.api.variant.ScopedArtifacts
import org.gradle.api.Action
import org.gradle.api.GradleException
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.api.file.Directory
import java.util.Base64

class LocaleCatalogPlugin : Plugin<Project> {
	override fun apply(project: Project) {
		val locales = project.extensions.create("localeEasyLocales", LocaleCatalogExtension::class.java)
		locales.generateFallbackCatalog.convention(false)
		locales.instrumentActivities.convention(false)
		locales.instrumentWebViewLoads.convention(false)
		locales.instrumentWebViewInflation.convention(false)
		locales.instrumentWebViewCreation.convention(false)
		locales.webViewContentViewActivities.convention(emptySet())
		locales.showInstrumentationHints.convention(true)

		project.pluginManager.withPlugin("com.android.application") {
			val android = project.extensions.getByType(ApplicationAndroidComponentsExtension::class.java)
			android.finalizeDsl(Action<ApplicationExtension> { it.buildFeatures.buildConfig = true })
			android.onVariants(android.selector().all(), Action<ApplicationVariant> { variant ->
				configureCatalog(project, variant, locales)
				configureInstrumentation(project, android, variant, locales)
			})
		}
	}

	private fun configureInstrumentation(
		project: Project,
		android: ApplicationAndroidComponentsExtension,
		variant: ApplicationVariant,
		locales: LocaleCatalogExtension,
	) {
		val activities = locales.instrumentActivities.get()
		val webViewLoads = locales.instrumentWebViewLoads.get()
		val inflation = locales.instrumentWebViewInflation.get()
		val creation = locales.instrumentWebViewCreation.get()
		val contentViewActivities = locales.webViewContentViewActivities.get()
		val hints = locales.showInstrumentationHints.get()
		if (contentViewActivities.isNotEmpty() && !creation) {
			throw GradleException("webViewContentViewActivities requires instrumentWebViewCreation.")
		}

		val enabledOptions = buildList {
			if (activities) add("ACTIVITIES")
			if (webViewLoads) add("WEB_VIEW_LOADS")
			if (inflation) add("WEB_VIEW_INFLATION")
			if (creation) add("WEB_VIEW_CREATION")
		}
		val fields = requireNotNull(variant.buildConfigFields)
		fields.put("LOCALE_EASY_INSTRUMENTATION", lintString(enabledOptions.joinToString(",")))
		if (hints) {
			for (option in enabledOptions) {
				fields.put("LOCALE_EASY_LINT_$option", BuildConfigField("boolean", true, LINT_COMMENT))
			}
		}

		if (creation) {
			variant.instrumentation.transformClassesWith(
				FragmentContentInstrumentation::class.java, InstrumentationScope.ALL,
			) {}
		}
		if (contentViewActivities.isNotEmpty()) {
			val names = contentViewActivities.sorted().joinToString("\n")
			val encoded = Base64.getEncoder().encodeToString(names.toByteArray())
			fields.put("LOCALE_EASY_CONTENT_VIEW_ACTIVITIES", lintString(encoded))
			if (hints) fields.put("LOCALE_EASY_LINT_CONTENT_VIEW_ACTIVITIES", lintString(encoded))
			variant.instrumentation.transformClassesWith(
				AppCompatContentInstrumentation::class.java, InstrumentationScope.ALL,
			) {}
		}
		if (enabledOptions.isEmpty()) return

		val task = project.tasks.register("instrumentLocaleEasyClasses_${variant.name}", InstrumentClasses::class.java) {
			it.instrumentActivities.set(activities)
			it.instrumentWebViewLoads.set(webViewLoads)
			it.instrumentWebViewInflation.set(inflation)
			it.instrumentWebViewCreation.set(creation)
			it.webViewContentViewActivities.set(contentViewActivities)
			it.classpath.from(variant.compileClasspath, android.sdkComponents.bootClasspath)
		}
		variant.artifacts.forScope(ScopedArtifacts.Scope.PROJECT).use(task).toTransform(
			ScopedArtifact.CLASSES,
			InstrumentClasses::inputJars,
			InstrumentClasses::inputDirectories,
			InstrumentClasses::outputJar,
		)
	}

	private fun configureCatalog(project: Project, variant: ApplicationVariant, extension: LocaleCatalogExtension) {
		val resources = requireNotNull(variant.sources.res)
		val roots = resources.static.map { layers -> layers.flatten().map(Directory::getAsFile) }
		val defaultLanguage = extension.defaultLanguage.orElse(roots.map(ResourceLocales::readDefaultLanguage))
		val catalogOptional = (extension.instrumentActivities.get()
			|| extension.instrumentWebViewLoads.get() || extension.instrumentWebViewInflation.get()
			|| extension.instrumentWebViewCreation.get()) && !extension.generateFallbackCatalog.get()
		val catalog = roots.zip(defaultLanguage) { directories, language ->
			if (catalogOptional && language.isEmpty()) emptyList()
			else ResourceLocales.discover(directories, ResourceLocales.validateDefaultLanguage(language))
		}

		requireNotNull(variant.buildConfigFields).putAll(catalog.map { tags ->
			if (tags.isEmpty()) emptyMap()
			else mapOf(
				"DEFAULT_LANGUAGE" to BuildConfigField(
					"String", quote(tags.first()), "Language of unqualified app resources.",
				),
				"SUPPORTED_LANGUAGES" to BuildConfigField(
					"String[]",
					tags.joinToString(", ", "new String[] {", "}", transform = ::quote),
					"Language tags from the variant's app resources.",
				),
			)
		})

		if (extension.generateFallbackCatalog.get()) {
			val output = project.layout.buildDirectory.dir("generated/localeEasy/${variant.name}")
			val task = project.tasks.register("generateLocaleEasyCatalog_${variant.name}", GenerateLocaleCatalog::class.java) {
				it.languageTags.set(catalog)
				it.outputDirectory.set(output)
			}
			resources.addGeneratedSourceDirectory(task, GenerateLocaleCatalog::outputDirectory)
		}
	}

	private fun lintString(value: String) = BuildConfigField("String", quote(value), LINT_COMMENT)

	private fun quote(value: String) = "\"$value\""

	private companion object {
		const val LINT_COMMENT = "LocaleEasy Lint variant configuration."
	}
}
