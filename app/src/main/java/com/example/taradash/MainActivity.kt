package com.example.taradash

import android.Manifest
import android.annotation.SuppressLint
import android.app.AlertDialog
import android.bluetooth.BluetoothManager
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.view.View
import android.widget.*
import androidx.activity.ComponentActivity
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val text = TextView(this).apply { textSize = 24f }
        fun button(label: String, action: () -> Unit) = Button(this).apply {
            this.text = label
            setOnClickListener { action() }
        }
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            fitsSystemWindows = true
            setPadding(48, 48, 48, 48)
            addView(text)
            addView(button("انتخاب آداپتور و اتصال") { choose() })
            addView(button("خواندن کدهای خطا") { Obd.readCodes() })
        }
        setContentView(ScrollView(this).apply { fitsSystemWindows = true; addView(root) })
        lifecycleScope.launch {
            Obd.data.collect {
                text.text = "وضعیت: ${it.status}\nدور موتور: ${it.rpm ?: "—"}\n" +
                    "سرعت: ${it.speed ?: "—"} km/h\nدمای آب: ${it.coolant ?: "—"} °C\n" +
                    "باتری: ${it.volt ?: "—"} V\n${it.warning}\nکد خطا: ${it.codes}"
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun choose() {
        if (Build.VERSION.SDK_INT >= 31 && checkSelfPermission(
                Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.BLUETOOTH_CONNECT), 1)
            return
        }
        val devices = getSystemService(BluetoothManager::class.java).adapter.bondedDevices.toList()
        AlertDialog.Builder(this)
            .setTitle("آداپتور OBD2")
            .setItems(devices.map { it.name ?: it.address }.toTypedArray()) { _, i ->
                Obd.prefs(this).edit().putString("address", devices[i].address).apply()
                Obd.connect(this)
            }.show()
    }
}
