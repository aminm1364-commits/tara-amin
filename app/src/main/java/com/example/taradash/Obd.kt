package com.example.taradash

import android.annotation.SuppressLint
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothSocket
import android.content.Context
import java.util.UUID
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow

data class CarData(
    val status: String = "متصل نیست",
    val rpm: Int? = null,
    val speed: Int? = null,
    val coolant: Int? = null,
    val volt: Double? = null,
    val codes: String = "—"
) {
    val warning: String
        get() = listOfNotNull(
            if ((coolant ?: 0) > 105) "دمای موتور بالاست!" else null,
            if ((rpm ?: 0) > 500 && (volt ?: 14.0) < 12.0) "ولتاژ باتری پایین است!" else null
        ).joinToString(" ").ifEmpty { "هشداری نیست" }
}

@SuppressLint("MissingPermission")
object Obd {
    val data = MutableStateFlow(CarData())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var job: Job? = null
    private var socket: BluetoothSocket? = null
    @Volatile private var wantCodes = false

    fun prefs(c: Context) = c.getSharedPreferences("obd", Context.MODE_PRIVATE)
    fun readCodes() { wantCodes = true }

    fun connect(context: Context) {
        if (job?.isActive == true) return
        val address = prefs(context).getString("address", null)
        if (address == null) {
            data.value = CarData(status = "در گوشی آداپتور را انتخاب کنید")
            return
        }
        val adapter = context.getSystemService(BluetoothManager::class.java).adapter
        job = scope.launch {
            try {
                data.value = CarData(status = "در حال اتصال...")
                val s = adapter.getRemoteDevice(address).createRfcommSocketToServiceRecord(
                    UUID.fromString("00001101-0000-1000-8000-00805F9B34FB"))
                socket = s
                s.connect()
                for (cmd in listOf("ATZ", "ATE0", "ATL0", "ATS0", "ATH0", "ATSP0")) send(s, cmd)
                send(s, "0100", 10000)
                val can = send(s, "ATDPN").trim().removePrefix("A")
                    .firstOrNull()?.let { it in "6789ABC" } == true
                data.value = CarData(status = "متصل")
                while (isActive) {
                    val rpm = pid(s, "0C", 2)?.let { it / 4 }
                    val speed = pid(s, "0D", 1)
                    val temp = pid(s, "05", 1)?.let { it - 40 }
                    val volt = send(s, "ATRV").filter { it.isDigit() || it == '.' }.toDoubleOrNull()
                    data.value = data.value.copy(rpm = rpm, speed = speed, coolant = temp, volt = volt)
                    if (wantCodes) {
                        wantCodes = false
                        data.value = data.value.copy(codes = parseCodes(send(s, "03", 8000), can))
                    }
                    delay(300)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                data.value = CarData(status = "خطا در اتصال، دوباره تلاش کنید")
            } finally {
                runCatching { socket?.close() }
            }
        }
    }

    private suspend fun send(s: BluetoothSocket, cmd: String, timeout: Long = 3000): String {
        s.outputStream.write("$cmd\r".toByteArray())
        val out = StringBuilder()
        val end = System.currentTimeMillis() + timeout
        while (System.currentTimeMillis() < end) {
            if (s.inputStream.available() > 0) {
                val c = s.inputStream.read().toChar()
                if (c == '>') return out.toString()
                out.append(c)
            } else delay(10)
        }
        throw java.io.IOException("timeout")
    }

    private suspend fun pid(s: BluetoothSocket, pid: String, bytes: Int): Int? {
        val r = send(s, "01$pid").replace(" ", "")
        val i = r.indexOf("41$pid")
        if (i < 0 || r.length < i + 4 + bytes * 2) return null
        return r.substring(i + 4, i + 4 + bytes * 2).toIntOrNull(16)
    }

    private fun parseCodes(raw: String, can: Boolean): String {
        if ("NODATA" in raw.replace(" ", "")) return "کد خطایی گزارش نشد"
        val lines = raw.split('\r', '\n').map { it.replace(" ", "") }.filter { it.isNotEmpty() }
        val frames = if (lines.any { ':' in it })
            listOf(lines.filter { ':' in it }.joinToString("") { it.substringAfter(':') })
        else lines
        val valid = frames.filter { it.startsWith("43") }
        if (valid.isEmpty()) return "خواندن کدها ناموفق بود"
        val codes = valid.flatMap { f ->
            val all = f.drop(if (can) 4 else 2).chunked(4).filter { it.length == 4 }
            if (can) all.take(f.substring(2).take(2).toIntOrNull(16) ?: 0) else all
        }.filter { it != "0000" }.mapNotNull { h ->
            val first = h[0].digitToIntOrNull(16) ?: return@mapNotNull null
            "${"PCBU"[first shr 2]}${first and 3}${h.substring(1)}"
        }
        return if (codes.isEmpty()) "کد خطایی گزارش نشد" else codes.distinct().joinToString("، ")
    }
}
