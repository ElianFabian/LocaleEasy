// This file runs on the Gradle JVM, where Android API levels do not apply.
@file:Suppress("NewApi")

package com.elianfabian.localeeasy.gradle

import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.Directory
import org.gradle.api.file.RegularFile
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.ListProperty
import org.gradle.api.provider.Property
import org.gradle.api.provider.SetProperty
import org.gradle.api.tasks.CacheableTask
import org.gradle.api.tasks.Classpath
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.OutputFile
import org.gradle.api.tasks.TaskAction
import org.objectweb.asm.ClassReader
import org.objectweb.asm.ClassVisitor
import org.objectweb.asm.ClassWriter
import org.objectweb.asm.MethodVisitor
import org.objectweb.asm.Opcodes
import java.io.IOException
import java.io.UncheckedIOException
import java.net.URLClassLoader
import java.nio.file.Files
import java.util.jar.JarEntry
import java.util.jar.JarFile
import java.util.jar.JarOutputStream

@CacheableTask
abstract class InstrumentClasses : DefaultTask() {
	@get:Classpath
	abstract val inputJars: ListProperty<RegularFile>

	@get:Classpath
	abstract val inputDirectories: ListProperty<Directory>

	@get:Classpath
	abstract val classpath: ConfigurableFileCollection

	@get:Input
	abstract val instrumentActivities: Property<Boolean>

	@get:Input
	abstract val instrumentWebViewLoads: Property<Boolean>

	@get:Input
	abstract val instrumentWebViewInflation: Property<Boolean>

	@get:Input
	abstract val instrumentWebViewCreation: Property<Boolean>

	@get:Input
	abstract val webViewContentViewActivities: SetProperty<String>

	@get:OutputFile
	abstract val outputJar: RegularFileProperty

	@TaskAction
	fun instrument() {
		val entries = readProjectEntries()
		val projectClasses = HashMap<String, ActivityClass>()
		for ((name, bytes) in entries) {
			if (name.endsWith(".class")) {
				val reader = ClassReader(bytes)
				projectClasses[reader.className] = ActivityClass.read(reader)
			}
		}

		val urls = classpath.files.map { it.toURI().toURL() }.toTypedArray()
		val output = outputJar.get().asFile.toPath()
		Files.createDirectories(output.parent)
		val activities = instrumentActivities.get()
		val webViewLoads = instrumentWebViewLoads.get()
		val inflation = instrumentWebViewInflation.get()
		val creation = instrumentWebViewCreation.get()
		val contentViewActivities = webViewContentViewActivities.get()

		URLClassLoader(urls, null).use { loader ->
			JarOutputStream(Files.newOutputStream(output)).use { jar ->
				if (loader.getResource("$LOCALE_EASY.class") == null) {
					throw GradleException("Add the LocaleEasy runtime dependency to enable LocaleEasy instrumentation.")
				}
				if (creation && loader.getResource("$WEB_VIEW_INFLATION.class") == null) {
					throw GradleException("Use a LocaleEasy runtime that supports instrumentWebViewCreation.")
				}
				if (contentViewActivities.isNotEmpty() && loader.getResource("$WEB_VIEW_CONTENT.class") == null) {
					throw GradleException("Use a LocaleEasy runtime that supports webViewContentViewActivities.")
				}
				if (contentViewActivities.isNotEmpty() &&
					loader.getResource("${AppCompatContentInstrumentation.RUNTIME_OWNER}.class") == null
				) {
					throw GradleException("Use a LocaleEasy runtime that supports AppCompat content inflation.")
				}

				val hierarchy = ClassHierarchy(projectClasses, loader)
				for ((name, bytes) in entries) {
					var outputBytes = bytes
					if (name.endsWith(".class")) {
						val reader = ClassReader(bytes)
						val parent = reader.superName
						val className = reader.className.replace('/', '.')
						var activity: ActivityClass? = null
						if (activities && parent !in projectClasses && hierarchy.isSubclassOf(parent, ACTIVITY)) {
							if (hierarchy.hasFinalAttach(parent)) {
								logger.warn(
									"LocaleEasy skipped $className because its superclass has a final " +
										"attachBaseContext outside the app module.",
								)
							}
							else activity = projectClasses[reader.className]
						}
						if (activity != null || webViewLoads || inflation || creation) {
							val rewriteContentView = className in contentViewActivities &&
								hierarchy.isSubclassOf(parent, ACTIVITY)
							val appCompatContentView = rewriteContentView && hierarchy.isSubclassOf(parent, APP_COMPAT_ACTIVITY)
							outputBytes = instrumentClass(
								reader, activity, hierarchy, webViewLoads, inflation, creation,
								rewriteContentView, appCompatContentView,
							)
						}
					}

					jar.putNextEntry(JarEntry(name).apply { time = 0 })
					jar.write(outputBytes)
					jar.closeEntry()
				}
			}
		}
	}

	private fun readProjectEntries(): Map<String, ByteArray> {
		val result = LinkedHashMap<String, ByteArray>()
		for (directory in inputDirectories.get()) {
			val root = directory.asFile.toPath()
			Files.walk(root).use { paths ->
				for (file in paths.filter(Files::isRegularFile).sorted().toList()) {
					val name = root.relativize(file).toString().replace('\\', '/')
					putEntry(result, name, Files.readAllBytes(file))
				}
			}
		}
		for (input in inputJars.get()) {
			JarFile(input.asFile).use { jar ->
				for (entry in jar.stream().filter { !it.isDirectory }.toList()) {
					jar.getInputStream(entry).use { content ->
						putEntry(result, entry.name, content.readAllBytes())
					}
				}
			}
		}
		return result
	}

	private fun putEntry(entries: MutableMap<String, ByteArray>, name: String, bytes: ByteArray) {
		if (entries.putIfAbsent(name, bytes) != null && name.endsWith(".class")) {
			throw GradleException("Duplicate class while instrumenting with LocaleEasy: $name")
		}
	}

	private fun instrumentClass(
		reader: ClassReader,
		activity: ActivityClass?,
		hierarchy: ClassHierarchy,
		webViewLoads: Boolean,
		inflation: Boolean,
		creation: Boolean,
		rewriteContentView: Boolean,
		appCompatContentView: Boolean,
	): ByteArray {
		val writer = ClassWriter(reader, ClassWriter.COMPUTE_MAXS)
		reader.accept(object : ClassVisitor(Opcodes.ASM9, writer) {
			private var wrappedSuperCall = false

			override fun visitMethod(
				access: Int, name: String, descriptor: String, signature: String?, exceptions: Array<out String>?,
			): MethodVisitor? {
				val method = super.visitMethod(access, name, descriptor, signature, exceptions)
				if (!webViewLoads && !inflation && !creation && (activity == null || activity.attachAccess < 0)) {
					return method
				}
				val rewriteHere = rewriteContentView && name == "onCreate" && descriptor == "(Landroid/os/Bundle;)V"
				return object : MethodVisitor(Opcodes.ASM9, method) {
					override fun visitMethodInsn(
						opcode: Int, owner: String, name: String, descriptor: String, isInterface: Boolean,
					) {
						if (activity != null && activity.attachAccess >= 0 &&
							opcode == Opcodes.INVOKESPECIAL && owner == activity.parent && isAttach(name, descriptor)
						) {
							wrapContext(this)
							wrappedSuperCall = true
						}
						val instanceCall = opcode == Opcodes.INVOKEVIRTUAL || opcode == Opcodes.INVOKESPECIAL
						val inflaterCall = (creation || inflation) && instanceCall &&
							isInflaterCall(hierarchy, owner, name, descriptor)
						if (webViewLoads && instanceCall && isWebViewLoad(name, descriptor) &&
							hierarchy.isSubtype(owner, WEB_VIEW)
						) {
							// Preserve the receiver and navigation arguments already on the stack.
							repairWebViewLocale()
						}
						val activityLayoutCall = (inflation || rewriteHere) && instanceCall &&
							isActivityLayoutCall(hierarchy, owner, name, descriptor)
						when {
							rewriteHere && opcode == Opcodes.INVOKEVIRTUAL && activityLayoutCall ->
								super.visitMethodInsn(
									Opcodes.INVOKESTATIC,
									if (appCompatContentView) AppCompatContentInstrumentation.RUNTIME_OWNER else WEB_VIEW_CONTENT,
									if (appCompatContentView) "setAppCompatContentView" else "setContentView",
									"(L$ACTIVITY;I)V", false,
								)
							creation && inflaterCall && opcode == Opcodes.INVOKEVIRTUAL ->
								super.visitMethodInsn(
									Opcodes.INVOKESTATIC, WEB_VIEW_INFLATION, "inflate",
									"(L$LAYOUT_INFLATER;${descriptor.substring(1)}", false,
								)
							else -> super.visitMethodInsn(opcode, owner, name, descriptor, isInterface)
						}
						if (creation && opcode == Opcodes.INVOKESPECIAL && name == "<init>" &&
							hierarchy.isSubtype(owner, WEB_VIEW)
						) {
							repairWebViewLocale()
						}
						if (inflation && (inflaterCall || activityLayoutCall)) {
							// Keep the layout result on the stack for the original caller.
							repairWebViewLocale()
						}
					}

					private fun repairWebViewLocale() {
						readCompanion(this)
						super.visitMethodInsn(Opcodes.INVOKEVIRTUAL, COMPANION, "fixWebViewLocale", "()V", false)
					}
				}
			}

			override fun visitEnd() {
				if (activity != null) {
					if (activity.attachAccess < 0) {
						val method = super.visitMethod(Opcodes.ACC_PROTECTED, ATTACH, ATTACH_DESCRIPTOR, null, null)
						method.visitCode()
						method.visitVarInsn(Opcodes.ALOAD, 0)
						method.visitVarInsn(Opcodes.ALOAD, 1)
						wrapContext(method)
						method.visitMethodInsn(Opcodes.INVOKESPECIAL, activity.parent, ATTACH, ATTACH_DESCRIPTOR, false)
						method.visitInsn(Opcodes.RETURN)
						method.visitMaxs(0, 0)
						method.visitEnd()
					}
					else if (!wrappedSuperCall) {
						throw GradleException(
							"Cannot find the superclass attachBaseContext call in ${reader.className.replace('/', '.')}",
						)
					}
				}
				super.visitEnd()
			}
		}, 0)
		return writer.toByteArray()
	}

	private class ActivityClass(val parent: String?) {
		var attachAccess = -1

		companion object {
			fun read(reader: ClassReader): ActivityClass {
				val metadata = ActivityClass(reader.superName)
				reader.accept(object : ClassVisitor(Opcodes.ASM9) {
					override fun visitMethod(
						access: Int, name: String, descriptor: String, signature: String?, exceptions: Array<out String>?,
					): MethodVisitor? {
						if (isAttach(name, descriptor)) metadata.attachAccess = access
						return null
					}
				}, ClassReader.SKIP_CODE or ClassReader.SKIP_DEBUG or ClassReader.SKIP_FRAMES)
				return metadata
			}
		}
	}

	private class ClassHierarchy(
		private val project: Map<String, ActivityClass>,
		private val loader: URLClassLoader,
	) {
		private val dependencies = HashMap<String, ActivityClass?>()

		fun isSubclassOf(name: String?, ancestor: String): Boolean {
			var current = name
			while (current != null) {
				if (current == ancestor) return true
				val type = find(current) ?: return false
				current = type.parent
			}
			return false
		}

		fun isSubtype(name: String, ancestor: String): Boolean =
			try {
				isSubclassOf(name, ancestor)
			}
			catch (error: IOException) {
				throw UncheckedIOException("Unable to resolve the hierarchy of $name", error)
			}

		fun hasFinalAttach(name: String?): Boolean {
			var current = name
			while (current != null) {
				val type = find(current) ?: return false
				if (type.attachAccess >= 0) return type.attachAccess and Opcodes.ACC_FINAL != 0
				current = type.parent
			}
			return false
		}

		private fun find(name: String): ActivityClass? {
			project[name]?.let { return it }
			if (name !in dependencies) {
				dependencies[name] = loader.getResourceAsStream("$name.class")?.use {
					ActivityClass.read(ClassReader(it))
				}
			}
			return dependencies[name]
		}
	}

	companion object {
		internal const val WEB_VIEW_INFLATION = "com/elianfabian/locale_easy/WebViewLayoutInflation"
		private const val ACTIVITY = "android/app/Activity"
		private const val APP_COMPAT_ACTIVITY = "androidx/appcompat/app/AppCompatActivity"
		private const val WEB_VIEW = "android/webkit/WebView"
		private const val LAYOUT_INFLATER = "android/view/LayoutInflater"
		private const val LOCALE_EASY = "com/elianfabian/locale_easy/LocaleEasy"
		private const val COMPANION = "$LOCALE_EASY\$Companion"
		private const val WEB_VIEW_CONTENT = "com/elianfabian/locale_easy/WebViewContentView"
		private const val ATTACH = "attachBaseContext"
		private const val CONTEXT = "Landroid/content/Context;"
		private const val ATTACH_DESCRIPTOR = "($CONTEXT)V"

		private fun isAttach(name: String, descriptor: String): Boolean =
			name == ATTACH && descriptor == ATTACH_DESCRIPTOR

		private fun isWebViewLoad(name: String, descriptor: String): Boolean = when (name) {
			"loadUrl" -> descriptor == "(Ljava/lang/String;)V" || descriptor == "(Ljava/lang/String;Ljava/util/Map;)V"
			"loadData" -> descriptor == "(Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;)V"
			"loadDataWithBaseURL" ->
				descriptor == "(Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;)V"
			else -> false
		}

		private fun isActivityLayoutCall(
			hierarchy: ClassHierarchy, owner: String, name: String, descriptor: String,
		): Boolean = name == "setContentView" && descriptor == "(I)V" && hierarchy.isSubtype(owner, ACTIVITY)

		private fun isInflaterCall(
			hierarchy: ClassHierarchy, owner: String, name: String, descriptor: String,
		): Boolean {
			if (name != "inflate") return false
			return when (descriptor) {
				"(ILandroid/view/ViewGroup;)Landroid/view/View;",
				"(ILandroid/view/ViewGroup;Z)Landroid/view/View;",
				"(Lorg/xmlpull/v1/XmlPullParser;Landroid/view/ViewGroup;)Landroid/view/View;",
				"(Lorg/xmlpull/v1/XmlPullParser;Landroid/view/ViewGroup;Z)Landroid/view/View;",
				-> hierarchy.isSubtype(owner, LAYOUT_INFLATER)
				else -> false
			}
		}

		private fun wrapContext(method: MethodVisitor) {
			// Keep the activity receiver under the context argument for the original super call.
			method.visitInsn(Opcodes.DUP)
			readCompanion(method)
			method.visitInsn(Opcodes.SWAP)
			method.visitMethodInsn(Opcodes.INVOKEVIRTUAL, COMPANION, "install", "($CONTEXT)V", false)

			readCompanion(method)
			method.visitMethodInsn(Opcodes.INVOKEVIRTUAL, COMPANION, "getInstance", "()L$LOCALE_EASY;", false)
			method.visitInsn(Opcodes.SWAP)
			method.visitMethodInsn(Opcodes.INVOKEINTERFACE, LOCALE_EASY, "localizedContext", "($CONTEXT)$CONTEXT", true)
		}

		private fun readCompanion(method: MethodVisitor) {
			method.visitFieldInsn(Opcodes.GETSTATIC, LOCALE_EASY, "Companion", "L$COMPANION;")
		}
	}
}
