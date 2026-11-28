package com.elianfabian.localeeasy.gradle

import com.android.build.api.instrumentation.AsmClassVisitorFactory
import com.android.build.api.instrumentation.ClassContext
import com.android.build.api.instrumentation.ClassData
import com.android.build.api.instrumentation.InstrumentationParameters
import org.gradle.api.GradleException
import org.objectweb.asm.ClassVisitor
import org.objectweb.asm.MethodVisitor
import org.objectweb.asm.Opcodes

abstract class AppCompatContentInstrumentation : AsmClassVisitorFactory<InstrumentationParameters.None> {
	override fun isInstrumentable(classData: ClassData): Boolean =
		classData.className == "androidx.appcompat.app.AppCompatDelegateImpl"

	override fun createClassVisitor(classContext: ClassContext, nextClassVisitor: ClassVisitor): ClassVisitor =
		object : ClassVisitor(Opcodes.ASM9, nextClassVisitor) {
			private var instrumented = false

			override fun visitMethod(
				access: Int, name: String, descriptor: String, signature: String?, exceptions: Array<out String>?,
			): MethodVisitor? {
				val method = super.visitMethod(access, name, descriptor, signature, exceptions)
				if (name != "setContentView" ||
					descriptor != "(I)V"
				) return method

				return object : MethodVisitor(Opcodes.ASM9, method) {
					override fun visitMethodInsn(
						opcode: Int, owner: String, name: String, descriptor: String, isInterface: Boolean,
					) {
						if (opcode == Opcodes.INVOKEVIRTUAL && owner == "android/view/LayoutInflater" &&
							name == "inflate" && descriptor == "(ILandroid/view/ViewGroup;)Landroid/view/View;"
						) {
							super.visitMethodInsn(
								Opcodes.INVOKESTATIC, RUNTIME_OWNER, "inflateAppCompatContent",
								"(Landroid/view/LayoutInflater;ILandroid/view/ViewGroup;)Landroid/view/View;",
								false,
							)
							instrumented = true
						}
						else super.visitMethodInsn(opcode, owner, name, descriptor, isInterface)
					}
				}
			}

			override fun visitEnd() {
				if (!instrumented) {
					throw GradleException(
						"LocaleEasy could not locate AppCompat's content inflation. " +
							"Use a supported AppCompat version or leave webViewContentViewActivities empty.",
					)
				}
				super.visitEnd()
			}
		}

	companion object {
		internal const val RUNTIME_OWNER = "com/elianfabian/locale_easy/AppCompatWebViewContent"
	}
}
