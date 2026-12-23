package com.hyper120.app.shizuku

import com.hyper120.app.IShell
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.InputStreamReader
import java.io.OutputStreamWriter

/**
 * Runs inside Shizuku with shell (adb) or root privileges.
 * Maintains a persistent shell writer for sub-millisecond refresh rate enforcement.
 */
class ShellService : IShell.Stub() {
    private var persistentProcess: Process? = null
    private var persistentWriter: BufferedWriter? = null

    override fun destroy() {
        runCatching {
            persistentWriter?.close()
            persistentProcess?.destroy()
        }
        System.exit(0)
    }

    override fun run(command: String): String {
        return try {
            val process = ProcessBuilder("sh", "-c", command)
                .redirectErrorStream(true)
                .start()
            val out = StringBuilder()
            BufferedReader(InputStreamReader(process.inputStream)).use { reader ->
                var line: String?
                while (reader.readLine().also { line = it } != null) {
                    out.append(line).append('\n')
                }
            }
            process.waitFor()
            out.toString().trim()
        } catch (e: Exception) {
            "Error: ${e.message}"
        }
    }

    @Synchronized
    override fun setSystemRefreshRate(minHz: Float, peakHz: Float) {
        val minVal = if (minHz <= 0f) "0" else minHz.toInt().toString()
        val peakVal = if (peakHz <= 0f) "0" else peakHz.toInt().toString()
        try {
            val writer = ensurePersistentShell()
            writer.write("settings put system min_refresh_rate $minVal\n")
            writer.write("settings put system peak_refresh_rate $peakVal\n")
            writer.flush()
        } catch (_: Exception) {
            persistentProcess = null
            persistentWriter = null
            run("settings put system min_refresh_rate $minVal && settings put system peak_refresh_rate $peakVal")
        }
    }

    private fun ensurePersistentShell(): BufferedWriter {
        val existingProc = persistentProcess
        val existingWriter = persistentWriter
        if (existingProc != null && existingProc.isAlive && existingWriter != null) {
            return existingWriter
        }
        val proc = ProcessBuilder("sh")
            .redirectErrorStream(true)
            .start()
        val writer = BufferedWriter(OutputStreamWriter(proc.outputStream))
        persistentProcess = proc
        persistentWriter = writer
        return writer
    }
}
