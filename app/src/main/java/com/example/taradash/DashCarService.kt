package com.example.taradash

import android.content.Intent
import androidx.car.app.*
import androidx.car.app.model.*
import androidx.car.app.validation.HostValidator
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class DashCarService : CarAppService() {
    // فقط برای استفاده شخصی
    override fun createHostValidator() = HostValidator.ALLOW_ALL_HOSTS_VALIDATOR
    override fun onCreateSession() = object : Session() {
        override fun onCreateScreen(intent: Intent): Screen = DashScreen(carContext)
    }
}

class DashScreen(context: CarContext) : Screen(context) {
    private var shown = Obd.data.value

    init {
        Obd.connect(context.applicationContext)
        lifecycleScope.launch {
            while (true) {
                delay(1000)
                if (Obd.data.value != shown) invalidate()
            }
        }
    }

    override fun onGetTemplate(): Template {
        val d = Obd.data.value
        shown = d
        fun row(title: String, value: String) = Row.Builder().setTitle(title).addText(value).build()
        fun action(title: String, run: () -> Unit) =
            Action.Builder().setTitle(title).setOnClickListener { run() }.build()
        val pane = Pane.Builder()
            .addRow(row("دور موتور و سرعت", "${d.rpm ?: "—"} rpm  |  ${d.speed ?: "—"} km/h"))
            .addRow(row("دمای آب و باتری", "${d.coolant ?: "—"} °C  |  ${d.volt ?: "—"} V"))
            .addRow(row("وضعیت", "${d.status} - ${d.warning}"))
            .addRow(row("کدهای خطا", d.codes))
            .addAction(action("اتصال") { Obd.connect(carContext.applicationContext) })
            .addAction(action("خواندن خطا") { Obd.readCodes() })
            .build()
        return PaneTemplate.Builder(pane)
            .setTitle("TaraDash")
            .setHeaderAction(Action.APP_ICON)
            .build()
    }
}
