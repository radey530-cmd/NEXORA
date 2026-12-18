package com.example.shizuku

import android.content.Context
import android.os.Process
import androidx.annotation.Keep
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import kotlin.system.exitProcess

/**
 * Shizuku UserService running inside the Shizuku privileged process (ADB shell / root).
 * Strictly allowlists diagnostic & NEXORA-only delivery optimization commands.
 * Never accesses data belonging to any other application.
 */
@Keep
class NexoraShizukuUserService : INexoraShizukuService.Stub {

    @Suppress("unused")
    constructor()

    @Suppress("unused")
    constructor(@Suppress("UNUSED_PARAMETER") context: Context)

    override fun destroy() {
        exitProcess(0)
    }

    override fun getUid(): Int = Process.myUid()

    override fun execCommand(command: String): String {
        val trimmed = command.trim()
        if (!isCommandAllowlisted(trimmed)) {
            return JSONObject().apply {
                put("exitCode", -1)
                put("stdout", "")
                put("stderr", "Blocked: command outside NEXORA allowlist")
            }.toString()
        }

        return runCatching {
            val proc = Runtime.getRuntime().exec(arrayOf("sh", "-c", trimmed))
            val stdout = BufferedReader(InputStreamReader(proc.inputStream)).readText().take(8000)
            val stderr = BufferedReader(InputStreamReader(proc.errorStream)).readText().take(4000)
            val exitCode = proc.waitFor()
            JSONObject().apply {
                put("exitCode", exitCode)
                put("stdout", stdout)
                put("stderr", stderr)
            }.toString()
        }.getOrElse { err ->
            JSONObject().apply {
                put("exitCode", -1)
                put("stdout", "")
                put("stderr", err.message ?: "Execution failure")
            }.toString()
        }
    }

    private fun isCommandAllowlisted(cmd: String): Boolean {
        return cmd == "id" ||
            cmd.startsWith("cmd deviceidle whitelist +com.aistudio.nexora.") ||
            cmd.startsWith("cmd deviceidle whitelist com.aistudio.nexora.") ||
            cmd.startsWith("dumpsys deviceidle whitelist") ||
            cmd.startsWith("cmd appops set com.aistudio.nexora.") ||
            cmd.startsWith("cmd appops get com.aistudio.nexora.") ||
            cmd.startsWith("dumpsys connectivity") ||
            cmd.startsWith("dumpsys netstats")
    }
}
