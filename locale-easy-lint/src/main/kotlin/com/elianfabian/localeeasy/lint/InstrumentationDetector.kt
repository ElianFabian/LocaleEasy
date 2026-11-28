package com.elianfabian.localeeasy.lint

import com.android.tools.lint.client.api.UElementHandler
import com.android.tools.lint.detector.api.Category
import com.android.tools.lint.detector.api.Detector
import com.android.tools.lint.detector.api.Implementation
import com.android.tools.lint.detector.api.Issue
import com.android.tools.lint.detector.api.JavaContext
import com.android.tools.lint.detector.api.Scope
import com.android.tools.lint.detector.api.Severity
import com.android.tools.lint.detector.api.SourceCodeScanner
import com.elianfabian.localeeasy.lint.ContentViewRewriteDetector.Companion.SILENCE_HINTS
import com.intellij.psi.PsiClass
import com.intellij.psi.PsiClassType
import com.intellij.psi.PsiMethod
import com.intellij.psi.PsiModifier
import org.jetbrains.uast.UCallExpression
import org.jetbrains.uast.UClass
import org.jetbrains.uast.UElement
import org.jetbrains.uast.USuperExpression
import org.jetbrains.uast.UastCallKind
import java.nio.file.Path

class InstrumentationDetector : Detector(), SourceCodeScanner {
	override fun getApplicableUastTypes(): List<Class<out UElement>> =
		listOf(UCallExpression::class.java, UClass::class.java)

	override fun createUastHandler(context: JavaContext): UElementHandler? {
		if (context.isTestSource) return null
		val config = ContentViewRewriteDetector.buildConfig(context) ?: return null
		val activities = flag(config, "ACTIVITIES")
		val creation = flag(config, "WEB_VIEW_CREATION")
		val inflation = flag(config, "WEB_VIEW_INFLATION")
		val loads = flag(config, "WEB_VIEW_LOADS")
		if (!activities && !creation && !inflation && !loads) return null
		val bindingPackage = requireNotNull(config.qualifiedName).replace(".BuildConfig", ".databinding.")

		return object : UElementHandler() {
			override fun visitClass(node: UClass) {
				if (activities) reportActivityContext(context, node)
			}

			override fun visitCallExpression(node: UCallExpression) {
				if (node.kind == UastCallKind.CONSTRUCTOR_CALL) {
					if (creation) reportConstructor(context, node)
					return
				}
				when (val name = node.methodName) {
					"setContentView" -> if (inflation) {
						val method = node.resolve() ?: return
						if (parameters(method, "int") && isType(context, receiver(node, method), ACTIVITY)) {
							reportLateInflation(context, node)
						}
					}
					"inflate" -> if (creation || inflation) {
						reportInflation(context, node, bindingPackage, creation, inflation)
					}
					"loadUrl", "loadData", "loadDataWithBaseURL" -> if (loads) reportLoad(context, node, name)
				}
			}
		}
	}

	private fun reportActivityContext(context: JavaContext, node: UClass) {
		val parent = node.javaPsi.superClass ?: return
		if (!isType(context, parent, ACTIVITY) || isAppSource(context, parent)) return
		if (parent.findMethodsByName("attachBaseContext", true).any {
				parameters(it, "android.content.Context") && it.hasModifierProperty(PsiModifier.FINAL)
			}) return

		val wrap = "LocaleEasy passes `localizedContext(base)` to `super.attachBaseContext(...)` " +
			"so the Activity's resources use the selected locales.$SILENCE_HINTS"
		val override = node.methods.firstOrNull {
			it.name == "attachBaseContext" && parameters(it.javaPsi, "android.content.Context")
		}
		if (override != null) {
			context.report(ACTIVITY_CONTEXT, override, context.getNameLocation(override), wrap)
		}
		else {
			context.report(
				ACTIVITY_CONTEXT, node, context.getNameLocation(node),
				"LocaleEasy generates an `attachBaseContext` override. $wrap"
			)
		}
	}

	private fun isAppSource(context: JavaContext, type: PsiClass): Boolean {
		val file = type.navigationElement.containingFile?.virtualFile ?: return false
		if (!file.isInLocalFileSystem) {
			return false
		}
		val path = Path.of(file.path)
		return context.project.javaSourceFolders.any { path.startsWith(it.toPath()) }
	}

	private fun reportConstructor(context: JavaContext, node: UCallExpression) {
		val constructor = node.resolve() ?: return
		val owner = constructor.containingClass
		if (isType(context, owner, WEB_VIEW)) {
			context.report(
				WEB_VIEW_CONSTRUCTION, node, context.getNameLocation(node),
				"$EARLY_REPAIR LocaleEasy inserts `fixWebViewLocale()` after this constructor returns.$SILENCE_HINTS"
			)
		}
		else if (parameters(constructor, "int") && owner?.qualifiedName in FRAGMENT_TYPES) {
			context.report(
				FRAGMENT_LAYOUT, node, context.getNameLocation(node),
				"$EARLY_REPAIR When AndroidX uses the layout ID, LocaleEasy routes " +
					"`Fragment.onCreateView` through its WebView-aware inflater, keeping the original container " +
					"and `attachToRoot = false`.$SILENCE_HINTS"
			)
		}
	}

	private fun reportInflation(
		context: JavaContext,
		node: UCallExpression,
		bindingPackage: String,
		creation: Boolean,
		inflation: Boolean,
	) {
		val method = node.resolve() ?: return
		val owner = receiver(node, method)
		val binding = owner?.qualifiedName?.startsWith(bindingPackage) == true &&
			isType(context, owner, "androidx.viewbinding.ViewBinding")
		if (
			!binding && (
				!isType(context, owner, INFLATER)
					|| !(parameters(method, "int", VIEW_GROUP)
					|| parameters(method, "int", VIEW_GROUP, "boolean")
					|| parameters(method, PARSER, VIEW_GROUP)
					|| parameters(method, PARSER, VIEW_GROUP, "boolean"))
				)
		) {
			return
		}

		if (creation && node.receiver !is USuperExpression) {
			val call = if (binding) "the `LayoutInflater.inflate(...)` call generated by View Binding"
			else "this `LayoutInflater.inflate(...)` call"
			val fallback = if (inflation) " The fallback also checks locales after inflation returns." else ""
			context.report(
				LAYOUT_INFLATION, node, context.getNameLocation(node),
				"$EARLY_REPAIR LocaleEasy routes $call through a WebView-aware clone of " +
					"the inflater and restores locales before inflating the next view.$fallback$SILENCE_HINTS"
			)
		}
		else if (inflation) {
			reportLateInflation(context, node)
		}
	}

	private fun reportLateInflation(context: JavaContext, node: UCallExpression) {
		context.report(
			LAYOUT_INFLATION, node, context.getNameLocation(node),
			"With the optional post-inflation hook, LocaleEasy inserts `fixWebViewLocale()` " +
				"after inflation returns to restore application resource locales changed by WebView on API 24+.$SILENCE_HINTS"
		)
	}

	private fun reportLoad(context: JavaContext, node: UCallExpression, name: String) {
		val method = node.resolve() ?: return
		if (!isType(context, receiver(node, method), WEB_VIEW)) return
		val supported = when (name) {
			"loadUrl" -> parameters(method, STRING) || parameters(method, STRING, "java.util.Map")
			"loadData" -> parameters(method, STRING, STRING, STRING)
			"loadDataWithBaseURL" -> parameters(method, STRING, STRING, STRING, STRING, STRING)
			else -> false
		}
		if (supported) {
			context.report(
				WEB_VIEW_LOAD, node, context.getNameLocation(node),
				"LocaleEasy inserts `fixWebViewLocale()` before this call to restore application resource " +
					"locales on API 24+. Use this fallback when creation happens outside instrumented paths, " +
					"for example in an SDK. If early repair already covers creation, you can leave " +
					"`instrumentWebViewLoads` disabled.$SILENCE_HINTS"
			)
		}
	}

	companion object {
		private const val ACTIVITY = "android.app.Activity"
		private const val INFLATER = "android.view.LayoutInflater"
		private const val WEB_VIEW = "android.webkit.WebView"
		private const val VIEW_GROUP = "android.view.ViewGroup"
		private const val PARSER = "org.xmlpull.v1.XmlPullParser"
		private const val STRING = "java.lang.String"
		private const val EARLY_REPAIR = "Creating a WebView can change the app's resource locales on API 24+, " +
			"causing later views in the same layout to load text in the wrong language."
		private val FRAGMENT_TYPES = setOf("androidx.fragment.app.Fragment", "androidx.fragment.app.DialogFragment")
		private val IMPLEMENTATION = Implementation(InstrumentationDetector::class.java, Scope.JAVA_FILE_SCOPE)

		val ACTIVITY_CONTEXT = issue(
			"LocaleEasyActivityContextRewrite",
			"LocaleEasy wraps this Activity's base context",
			"The plugin supplies a localized Activity context before views read its resources.",
		)
		val WEB_VIEW_CONSTRUCTION = issue(
			"LocaleEasyWebViewConstructionRewrite",
			"LocaleEasy repairs locales after WebView construction",
			EARLY_REPAIR,
		)
		val LAYOUT_INFLATION = issue(
			"LocaleEasyLayoutInflationRewrite",
			"LocaleEasy instruments this layout inflation",
			"The plugin checks for changes to application resource locales during or after layout inflation.",
		)
		val WEB_VIEW_LOAD = issue(
			"LocaleEasyWebViewLoadRewrite",
			"LocaleEasy repairs locales before WebView navigation",
			"The optional navigation fallback repairs application resource locales when a WebView was created " +
				"outside the instrumented paths, such as by a dependency.",
		)
		val FRAGMENT_LAYOUT = issue(
			"LocaleEasyFragmentLayoutRewrite",
			"LocaleEasy instruments AndroidX Fragment layout inflation",
			EARLY_REPAIR,
		)

		private fun issue(id: String, title: String, explanation: String): Issue = Issue.create(
			id, title, "$explanation The source code can stay as written.",
			Category.I18N, 2, Severity.INFORMATIONAL, IMPLEMENTATION,
		)

		internal fun flag(config: PsiClass, name: String): Boolean =
			config.findFieldByName("LOCALE_EASY_LINT_$name", false)?.computeConstantValue() == true

		internal fun receiver(node: UCallExpression, method: PsiMethod): PsiClass? {
			val type = node.receiverType
			return if (type is PsiClassType) type.resolve() else method.containingClass
		}

		internal fun isType(context: JavaContext, type: PsiClass?, name: String): Boolean =
			type != null && (type.qualifiedName == name || context.evaluator.inheritsFrom(type, name, false))

		internal fun parameters(method: PsiMethod, vararg types: String): Boolean {
			val parameters = method.parameterList.parameters
			return parameters.size == types.size && parameters.indices.all { index ->
				val type = parameters[index].type
				val rawType = if (type is PsiClassType) type.rawType() else type
				rawType.equalsToText(types[index])
			}
		}
	}
}
