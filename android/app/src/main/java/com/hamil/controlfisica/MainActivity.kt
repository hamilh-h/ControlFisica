package com.hamil.controlfisica

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.app.AlertDialog
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothSocket
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.HapticFeedbackConstants
import android.view.KeyEvent
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.TextView
import android.widget.Toast
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStream
import java.util.UUID
import java.util.concurrent.Executors

@SuppressLint("MissingPermission")
class MainActivity : Activity() {

    private val uuidSpp: UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")

    private lateinit var txtEstado: TextView
    private lateinit var txtDiapo: TextView
    private lateinit var txtTiempo: TextView
    private lateinit var txtTitulo: TextView
    private lateinit var btnConectar: Button
    private lateinit var btnIniciar: Button
    private lateinit var btnNegro: Button

    private var adapter: BluetoothAdapter? = null
    private var socket: BluetoothSocket? = null
    private var salida: OutputStream? = null
    private val envios = Executors.newSingleThreadExecutor()

    private val titulos = mutableListOf<String>()
    private var mostrarListaAlLlegar = false
    private var actual = 0
    private var corriendo = false

    private val handler = Handler(Looper.getMainLooper())
    private var inicioCrono = 0L
    private var cronoActivo = false

    private val tick = object : Runnable {
        override fun run() {
            if (cronoActivo) {
                val seg = (SystemClock.elapsedRealtime() - inicioCrono) / 1000
                txtTiempo.text = String.format("%02d:%02d", seg / 60, seg % 60)
                handler.postDelayed(this, 500)
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        txtEstado = findViewById(R.id.txtEstado)
        txtDiapo = findViewById(R.id.txtDiapo)
        txtTiempo = findViewById(R.id.txtTiempo)
        txtTitulo = findViewById(R.id.txtTitulo)
        btnConectar = findViewById(R.id.btnConectar)
        btnIniciar = findViewById(R.id.btnIniciar)
        btnNegro = findViewById(R.id.btnNegro)

        adapter = (getSystemService(BLUETOOTH_SERVICE) as BluetoothManager).adapter

        btnConectar.setOnClickListener {
            if (socket != null) desconectar() else elegirDispositivo()
        }
        findViewById<View>(R.id.zonaTocar).setOnClickListener {
            it.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
            enviar("SIG")
        }
        findViewById<Button>(R.id.btnAnterior).setOnClickListener { enviar("ANT") }
        findViewById<Button>(R.id.btnEjercicios).setOnClickListener {
            if (socket == null) {
                aviso("Primero conectate a la PC")
            } else {
                mostrarListaAlLlegar = true
                enviar("LISTA")
            }
        }
        btnIniciar.setOnClickListener { enviar(if (corriendo) "TERMINAR" else "INICIAR") }
        btnNegro.setOnClickListener { enviar("NEGRO") }
        txtTiempo.setOnClickListener { reiniciarCrono() }

        pedirPermiso()
    }

    private fun pedirPermiso() {
        if (Build.VERSION.SDK_INT >= 31 &&
            checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.BLUETOOTH_CONNECT), 1)
        }
    }

    private fun tienePermiso(): Boolean {
        return Build.VERSION.SDK_INT < 31 ||
            checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED
    }

    private fun elegirDispositivo() {
        val bt = adapter
        if (bt == null) {
            aviso("Este celu no tiene Bluetooth")
            return
        }
        if (!tienePermiso()) {
            pedirPermiso()
            return
        }
        if (!bt.isEnabled) {
            aviso("Prendé el Bluetooth")
            return
        }
        val vinculados = bt.bondedDevices.toList()
        if (vinculados.isEmpty()) {
            aviso("Vinculá primero la PC desde los ajustes de Bluetooth")
            return
        }
        val nombres = vinculados.map { it.name ?: it.address }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle("Elegí la PC")
            .setItems(nombres) { _, i -> conectar(vinculados[i]) }
            .show()
    }

    private fun conectar(dispositivo: BluetoothDevice) {
        txtEstado.text = "Conectando…"
        txtEstado.setTextColor(0xFFFFD54F.toInt())
        Thread {
            try {
                adapter?.cancelDiscovery()
                val s = dispositivo.createRfcommSocketToServiceRecord(uuidSpp)
                s.connect()
                socket = s
                salida = s.outputStream
                runOnUiThread {
                    txtEstado.text = "Conectado: ${dispositivo.name}"
                    txtEstado.setTextColor(0xFF81C784.toInt())
                    btnConectar.text = "Desconectar"
                }
                enviar("LISTA")
                leer(s)
            } catch (e: Exception) {
                runOnUiThread {
                    aviso("No se pudo conectar. ¿Está abierto el programa en la PC?")
                    marcarDesconectado()
                }
            }
        }.start()
    }

    private fun leer(s: BluetoothSocket) {
        try {
            val lector = BufferedReader(InputStreamReader(s.inputStream, Charsets.UTF_8))
            while (true) {
                val linea = lector.readLine() ?: break
                runOnUiThread { procesar(linea.trim()) }
            }
        } catch (_: Exception) {
        }
        runOnUiThread {
            if (socket === s) {
                socket = null
                aviso("Se cortó la conexión")
                marcarDesconectado()
            }
        }
    }

    private fun procesar(linea: String) {
        val p = linea.split("|")
        when (p[0]) {
            "ESTADO" -> if (p.size >= 5) actualizarEstado(p)
            "LISTA" -> titulos.clear()
            "S" -> if (p.size >= 3) titulos.add(p.subList(2, p.size).joinToString("|"))
            "FIN_LISTA" -> {
                if (mostrarListaAlLlegar) {
                    mostrarListaAlLlegar = false
                    mostrarEjercicios()
                }
            }
            "ERROR" -> aviso(p.getOrElse(1) { "Error en la PC" })
        }
    }

    private fun actualizarEstado(p: List<String>) {
        actual = p[1].toIntOrNull() ?: 0
        val total = p[2].toIntOrNull() ?: 0
        val ahoraCorre = p[3] == "1"
        val negro = p[4] == "1"

        txtDiapo.text = if (actual > 0) "$actual / $total" else "– / $total"
        txtTitulo.text = if (actual in 1..titulos.size) titulos[actual - 1] else ""

        if (ahoraCorre && !corriendo) arrancarCrono()
        if (!ahoraCorre && corriendo) frenarCrono()
        corriendo = ahoraCorre

        btnIniciar.text = if (corriendo) "Terminar" else "Iniciar"
        btnNegro.setBackgroundResource(if (negro) R.drawable.boton_activo else R.drawable.boton)
        btnNegro.setTextColor(if (negro) 0xFF12171E.toInt() else 0xFFFFFFFF.toInt())
    }

    private fun mostrarEjercicios() {
        if (titulos.isEmpty()) {
            aviso("La presentación no tiene diapositivas")
            return
        }
        val items = titulos.mapIndexed { i, t -> "${i + 1}. $t" }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle("Ir a…")
            .setSingleChoiceItems(items, actual - 1) { d, i ->
                enviar("IR|${i + 1}")
                d.dismiss()
            }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    private fun enviar(cmd: String) {
        val out = salida
        if (socket == null || out == null) {
            aviso("No estás conectado")
            return
        }
        envios.execute {
            try {
                out.write((cmd + "\n").toByteArray(Charsets.UTF_8))
                out.flush()
            } catch (_: Exception) {
            }
        }
    }

    private fun desconectar() {
        val s = socket
        socket = null
        try {
            s?.close()
        } catch (_: Exception) {
        }
        marcarDesconectado()
    }

    private fun marcarDesconectado() {
        salida = null
        txtEstado.text = "Desconectado"
        txtEstado.setTextColor(0xFFFF8A80.toInt())
        btnConectar.text = "Conectar"
    }

    private fun arrancarCrono() {
        if (!cronoActivo) {
            inicioCrono = SystemClock.elapsedRealtime()
            cronoActivo = true
            handler.post(tick)
        }
    }

    private fun frenarCrono() {
        cronoActivo = false
    }

    private fun reiniciarCrono() {
        inicioCrono = SystemClock.elapsedRealtime()
        txtTiempo.text = "00:00"
        aviso("Cronómetro reiniciado")
    }

    private fun aviso(texto: String) {
        Toast.makeText(this, texto, Toast.LENGTH_SHORT).show()
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (socket != null) {
            if (keyCode == KeyEvent.KEYCODE_VOLUME_UP) {
                enviar("SIG")
                return true
            }
            if (keyCode == KeyEvent.KEYCODE_VOLUME_DOWN) {
                enviar("ANT")
                return true
            }
        }
        return super.onKeyDown(keyCode, event)
    }

    override fun onDestroy() {
        super.onDestroy()
        desconectar()
        envios.shutdown()
    }
}
