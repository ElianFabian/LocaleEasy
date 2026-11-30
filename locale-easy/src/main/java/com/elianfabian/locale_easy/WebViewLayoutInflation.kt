@file:JvmName("WebViewLayoutInflation")

package com.elianfabian.locale_easy

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.os.Build
import android.os.Looper
import android.util.AttributeSet
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.webkit.WebView
import org.xmlpull.v1.XmlPullParser

/**
 * Entry point for the Gradle plugin's layout inflation rewrite. The overloads forward the
 * original resource or parser, root, and attachment behavior to [LayoutInflater].
 *
 * On the main thread from API 24 onward, they use a clone with the same context and a
 * [WebViewRepairFactory]. Other calls use the original inflater.
 */
@Suppress("Unused")
@PublishedApi
internal fun inflate(inflater: LayoutInflater, resource: Int, root: ViewGroup?): View =
	withWebViewRepair(inflater).inflate(resource, root)

// Also called from the AndroidX Fragment.onCreateView bytecode for Fragment(layoutId).
@Suppress("Unused")
@PublishedApi
internal fun inflate(inflater: LayoutInflater, resource: Int, root: ViewGroup?, attach: Boolean): View =
	withWebViewRepair(inflater).inflate(resource, root, attach)

@Suppress("Unused")
@PublishedApi
internal fun inflate(inflater: LayoutInflater, parser: XmlPullParser, root: ViewGroup?): View =
	withWebViewRepair(inflater).inflate(parser, root)

@Suppress("Unused")
@PublishedApi
internal fun inflate(inflater: LayoutInflater, parser: XmlPullParser, root: ViewGroup?, attach: Boolean): View =
	withWebViewRepair(inflater).inflate(parser, root, attach)

private fun withWebViewRepair(inflater: LayoutInflater): LayoutInflater {
	if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N || Looper.myLooper() != Looper.getMainLooper()) {
		return inflater
	}
	val clone = inflater.cloneInContext(inflater.context)
	clone.factory2 = WebViewRepairFactory(clone.factory, clone.factory2, clone.filter, inflater.windowActivity())
	return clone
}

private fun LayoutInflater.windowActivity(): Activity? {
	var host = context
	while (host is ContextWrapper) {
		if (host is Activity) return host.takeIf { it.layoutInflater === this }
		host = host.baseContext
	}
	return null
}

/**
 * Handles XML tags for WebView and its subclasses. Gives the existing public factory the
 * first chance to create the view. Repairs application resources as soon as a WebView
 * exists, so subsequent views in the layout can read localized resources.
 */
private class WebViewRepairFactory(
	private val existingFactory: LayoutInflater.Factory?,
	private val existingFactory2: LayoutInflater.Factory2?,
	private val filter: LayoutInflater.Filter?,
	private val windowActivity: Activity?,
) : LayoutInflater.Factory2 {
	override fun onCreateView(parent: View?, name: String, context: Context, attrs: AttributeSet): View? {
		val webViewClass = resolveWebViewClass(name, context) ?: return null

		val view = when (val factory = existingFactory2) {
			null -> existingFactory?.onCreateView(name, context, attrs)
			else -> factory.onCreateView(parent, name, context, attrs)
		} ?: windowActivity?.takeUnless { it === existingFactory2 }?.onCreateView(parent, name, context, attrs)
		?: if (filter?.onLoadClass(webViewClass) == false) {
			return null
		}
		else if (webViewClass == WebView::class.java) {
			WebView(context, attrs)
		}
		else {
			webViewClass.getConstructor(Context::class.java, AttributeSet::class.java).newInstance(context, attrs)
		}
		if (view is WebView) LocaleEasy.fixWebViewLocale()
		return view
	}

	override fun onCreateView(name: String, context: Context, attrs: AttributeSet): View? =
		onCreateView(null, name, context, attrs)

	private fun resolveWebViewClass(name: String, context: Context): Class<out WebView>? {
		if (name == "WebView" || name == "android.webkit.WebView") return WebView::class.java
		if ('.' !in name) return null
		val type = try {
			Class.forName(name, false, context.classLoader)
		}
		catch (_: ClassNotFoundException) {
			return null
		}
		return if (WebView::class.java.isAssignableFrom(type)) type.asSubclass(WebView::class.java) else null
	}
}
