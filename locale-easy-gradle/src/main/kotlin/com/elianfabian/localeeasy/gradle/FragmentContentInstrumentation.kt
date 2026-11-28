package com.elianfabian.localeeasy.gradle

import com.android.build.api.instrumentation.AsmClassVisitorFactory
import com.android.build.api.instrumentation.ClassContext
import com.android.build.api.instrumentation.ClassData
import com.android.build.api.instrumentation.InstrumentationParameters
import org.gradle.api.GradleException
import org.objectweb.asm.ClassVisitor
import org.objectweb.asm.MethodVisitor
import org.objectweb.asm.Opcodes

abstract class FragmentContentInstrumentation : AsmClassVisitorFactory<InstrumentationParameters.None> {
	override fun isInstrumentable(classData: ClassData): Boolean =
		classData.className == "androidx.fragment.app.Fragment"

	override fun createClassVisitor(classContext: ClassContext, nextClassVisitor: ClassVisitor): ClassVisitor =
		object : ClassVisitor(Opcodes.ASM9, nextClassVisitor) {
			private var instrumented = false

			override fun visitMethod(
				access: Int, name: String, descriptor: String, signature: String?, exceptions: Array<out String>?,
			): MethodVisitor? {
				val method = super.visitMethod(access, name, descriptor, signature, exceptions)
				if (name != "onCreateView" ||
					descriptor != "(Landroid/view/LayoutInflater;Landroid/view/ViewGroup;Landroid/os/Bundle;)Landroid/view/View;"
				) return method

				return object : MethodVisitor(Opcodes.ASM9, method) {
					override fun visitMethodInsn(
						opcode: Int, owner: String, name: String, descriptor: String, isInterface: Boolean,
					) {
						if (opcode == Opcodes.INVOKEVIRTUAL && owner == "android/view/LayoutInflater" &&
							name == "inflate" && descriptor == "(ILandroid/view/ViewGroup;Z)Landroid/view/View;"
						) {
							super.visitMethodInsn(
								Opcodes.INVOKESTATIC, InstrumentClasses.WEB_VIEW_INFLATION, "inflate",
								"(Landroid/view/LayoutInflater;ILandroid/view/ViewGroup;Z)Landroid/view/View;",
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
						"LocaleEasy could not locate AndroidX Fragment's content inflation. " +
							"Use a supported Fragment version or disable instrumentWebViewCreation.",
					)
				}
				super.visitEnd()
			}
		}
}
