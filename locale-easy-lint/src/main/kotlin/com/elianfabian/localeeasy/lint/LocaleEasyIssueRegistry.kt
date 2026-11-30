package com.elianfabian.localeeasy.lint

import com.android.tools.lint.client.api.IssueRegistry
import com.android.tools.lint.client.api.Vendor
import com.android.tools.lint.detector.api.CURRENT_API
import com.android.tools.lint.detector.api.Issue

class LocaleEasyIssueRegistry : IssueRegistry() {
	override val issues: List<Issue>
		get() = listOf(
			ContentViewRewriteDetector.ISSUE,
			InstrumentationDetector.ACTIVITY_CONTEXT,
			InstrumentationDetector.WEB_VIEW_CONSTRUCTION,
			InstrumentationDetector.LAYOUT_INFLATION,
			InstrumentationDetector.WEB_VIEW_LOAD,
			InstrumentationDetector.FRAGMENT_LAYOUT,
			ManualIntegrationDetector.ACTIVITY_CONTEXT,
			ManualIntegrationDetector.ALL_ACTIVITY_CONTEXTS,
			ManualIntegrationDetector.WEB_VIEW_CREATION,
			ManualIntegrationDetector.WEB_VIEW_INFLATION,
		)
	override val api = CURRENT_API
	override val minApi = CURRENT_API
	override val vendor = Vendor(
		vendorName = "LocaleEasy",
		identifier = "com.elianfabian.localeeasy",
		feedbackUrl = "https://github.com/ElianFabian/LocaleEasy/issues",
	)
}
