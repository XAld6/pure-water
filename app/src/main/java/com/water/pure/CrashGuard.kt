package com.water.pure

import android.content.Context
import java.io.File

/**
 * 崩溃记录与回显。
 *
 * 【设计动机】
 * 前几轮修复都卡在同一个问题：崩溃发生在 Application 阶段时，
 * 任何「当场弹窗」的方案都可能失效（进程已被系统回收），
 * 导致用户只看到黑屏，无法反馈任何信息。
 *
 * 本类的解法是**跨启动持久化**：
 * 1. 崩溃时用同步 IO 把堆栈写进文件（不能用 apply() 异步写，进程立刻会被杀）
 * 2. 下次启动时读取该文件，若存在则展示
 * 这样无论崩溃多早、ROM 多严格，只要用户再打开一次就能看到原因。
 */
object CrashGuard {

    private const val FILE_NAME = "last_crash_summary.txt"
    private var installed = false

    fun install(app: android.app.Application) {
        if (installed) return
        installed = true
        File(app.filesDir, "last_crash.txt").delete()

        val default = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            try {
                val stack = buildString {
                    appendLine(throwable.javaClass.name)
                    throwable.stackTrace.take(12).forEach { frame ->
                        appendLine("${frame.className}.${frame.methodName}:${frame.lineNumber}")
                    }
                }
                persist(app, stack)

            } catch (e: Throwable) {
                // 兜底逻辑本身失败，交回系统默认处理
            } finally {
                default?.uncaughtException(thread, throwable)
            }
        }
    }

    /** 同步写入：必须用 commit / 直接文件写，不能异步 */
    private fun persist(context: Context, stack: String) {
        try {
            File(context.filesDir, FILE_NAME).writeText(
                buildString {
                    append("时间: ").append(java.util.Date()).append("\n")
                    append("设备: ").append(android.os.Build.MANUFACTURER).append(" ")
                        .append(android.os.Build.MODEL).append("\n")
                    append("系统: Android ").append(android.os.Build.VERSION.RELEASE)
                        .append(" (API ").append(android.os.Build.VERSION.SDK_INT).append(")\n")
                    append("\n===== 堆栈 =====\n")
                    append(stack)
                },
            )
        } catch (e: Throwable) {
            // 写不进去也无能为力
        }
    }

    /** 读取上次崩溃记录 */
    fun readCrash(context: Context): String? = try {
        val file = File(context.filesDir, FILE_NAME)
        if (file.exists()) file.readText().takeIf { it.isNotBlank() } else null
    } catch (e: Throwable) {
        null
    }

    fun clearCrash(context: Context) {
        try {
            File(context.filesDir, FILE_NAME).delete()
        } catch (e: Throwable) {
            // ignore
        }
    }
}

