package com.hamil.controlfisica

import android.Manifest
import android.animation.ObjectAnimator
import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.app.Activity
import android.app.Dialog
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothSocket
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.Window
import android.view.ViewGroup
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import android.widget.BaseAdapter
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView
import android.widget.Toast
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStream
import java.util.UUID
import java.util.concurrent.Executors

@SuppressLint("MissingPermission", "ClickableViewAccessibility", "SetTextI18n")
class MainActivity : Activity() {

    private val uuidSpp: UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")

    private lateinit var txtEstado: TextView
    private lateinit var punto: View
    private lateinit var txtDiapo: TextView
    private lateinit var txtTiempo: TextView
    private lateinit var txtTitulo: TextView
    private lateinit var barra: View
    private lateinit var zonaTocar: View
    private lateinit var onda: View
    private lateinit var flecha: View
    private lateinit var txtTocar: TextView
    private lateinit var btnConectar: TextView
    private lateinit var btnIniciar: TextView
    private lateinit var btnNegro: TextView

    private var adapter: BluetoothAdapter? = null
    private var socket: BluetoothSocket? = null
    private var salida: OutputStream? = null
    private val envios = Executors.newSingleThreadExecutor()

    private val titulos = mutableListOf<String>()
    private var mostrarListaAlLlegar = false
    private var actual = 0
    private var total = 0
    private var corriendo = false
    private var negro = false

    private val handler = Handler(Looper.getMainLooper())
    private var inicioCrono = 0L
    private var cronoActivo = false
    private var pulso: ObjectAnimator? = null
    private var toqueX = 0f
    private var toqueY = 0f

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
        punto = findViewById(R.id.punto)
        txtDiapo = findViewById(R.id.txtDiapo)
        txtTiempo = findViewById(R.id.txtTiempo)
        txtTitulo = findViewById(R.id.txtTitulo)
        barra = findViewById(R.id.barra)
        zonaTocar = findViewById(R.id.zonaTocar)
        onda = findViewById(R.id.onda)
        flecha = findViewById(R.id.flecha)
        txtTocar = findViewById(R.id.txtTocar)
        btnConectar = findViewById(R.id.btnConectar)
        btnIniciar = findViewById(R.id.btnIniciar)
        btnNegro = findViewById(R.id.btnNegro)

        adapter = (getSystemService(BLUETOOTH_SERVICE) as BluetoothManager).adapter

        zonaTocar.clipToOutline = true
        barra.pivotX = 0f
        barra.scaleX = 0f
        colorPunto(0xFFFF5C7A.toInt())

        btnConectar.setOnClickListener {
            rebote(it)
            if (socket != null) desconectar() else elegirDispositivo()
        }

        zonaTocar.setOnTouchListener { v, e ->
            when (e.action) {
                MotionEvent.ACTION_DOWN -> {
                    toqueX = e.x
                    toqueY = e.y
                    v.animate().scaleX(0.97f).scaleY(0.97f).setDuration(90).start()
                }
                MotionEvent.ACTION_UP -> {
                    v.animate().scaleX(1f).scaleY(1f).setDuration(260)
                        .setInterpolator(OvershootInterpolator(3f)).start()
                    v.performClick()
                }
                MotionEvent.ACTION_CANCEL -> v.animate().scaleX(1f).scaleY(1f).setDuration(150).start()
            }
            true
        }
        zonaTocar.setOnClickListener {
            it.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
            animarOnda()
            animarFlecha(1)
            enviar("SIG")
        }

        findViewById<View>(R.id.btnAnterior).setOnClickListener {
            rebote(it)
            animarFlecha(-1)
            enviar("ANT")
        }
        findViewById<View>(R.id.btnEjercicios).setOnClickListener {
            rebote(it)
            if (socket == null) {
                aviso("Primero conectate a la PC")
            } else {
                mostrarListaAlLlegar = true
                enviar("LISTA")
            }
        }
        btnIniciar.setOnClickListener {
            rebote(it)
            enviar(if (corriendo) "TERMINAR" else "INICIAR")
        }
        btnNegro.setOnClickListener {
            rebote(it)
            enviar("NEGRO")
        }
        findViewById<View>(R.id.cardTiempo).setOnClickListener {
            rebote(it)
            reiniciarCrono()
        }

        animarEntrada()
        pedirPermiso()
    }

    private fun animarEntrada() {
        val raiz = findViewById<ViewGroup>(R.id.raiz)
        for (i in 0 until raiz.childCount) {
            val v = raiz.getChildAt(i)
            v.alpha = 0f
            v.translationY = 60f
            v.animate().alpha(1f).translationY(0f)
                .setStartDelay(80L * i).setDuration(500)
                .setInterpolator(DecelerateInterpolator(2f)).start()
        }
    }

    private fun rebote(v: View) {
        v.animate().scaleX(0.94f).scaleY(0.94f).setDuration(80).withEndAction {
            v.animate().scaleX(1f).scaleY(1f).setDuration(250)
                .setInterpolator(OvershootInterpolator(4f)).start()
        }.start()
    }

    private fun animarOnda() {
        onda.animate().cancel()
        onda.x = toqueX - onda.width / 2f
        onda.y = toqueY - onda.height / 2f
        onda.scaleX = 0.2f
        onda.scaleY = 0.2f
        onda.alpha = 0.35f
        val escala = (maxOf(zonaTocar.width, zonaTocar.height) * 2.2f) / onda.width
        onda.animate().scaleX(escala).scaleY(escala).alpha(0f)
            .setDuration(550).setInterpolator(DecelerateInterpolator()).start()
    }

    private fun animarFlecha(dir: Int) {
        flecha.animate().cancel()
        flecha.translationX = 0f
        flecha.animate().translationX(30f * dir).setDuration(120).withEndAction {
            flecha.animate().translationX(0f).setDuration(300)
                .setInterpolator(OvershootInterpolator(3f)).start()
        }.start()
    }

    private fun colorPunto(color: Int) {
        punto.backgroundTintList = ColorStateList.valueOf(color)
    }

    private fun pulsar(si: Boolean) {
        pulso?.cancel()
        punto.alpha = 1f
        if (si) {
            pulso = ObjectAnimator.ofFloat(punto, "alpha", 1f, 0.2f).apply {
                duration = 600
                repeatMode = ValueAnimator.REVERSE
                repeatCount = ValueAnimator.INFINITE
                start()
            }
        }
    }

    private fun cambiarEstado(texto: String, color: Int, pulsando: Boolean) {
        txtEstado.animate().alpha(0f).setDuration(120).withEndAction {
            txtEstado.text = texto
            txtEstado.animate().alpha(1f).setDuration(200).start()
        }.start()
        colorPunto(color)
        pulsar(pulsando)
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
        val nombres = vinculados.map { it.name ?: it.address }
        mostrarHoja("Elegí la PC", "Dispositivos vinculados", nombres, -1) { i ->
            conectar(vinculados[i])
        }
    }

    private fun conectar(dispositivo: BluetoothDevice) {
        cambiarEstado("Conectando…", 0xFFFFB547.toInt(), true)
        Thread {
            try {
                adapter?.cancelDiscovery()
                val s = abrirSocket(dispositivo)
                socket = s
                salida = s.outputStream
                runOnUiThread {
                    cambiarEstado("Conectado · ${dispositivo.name}", 0xFF22C08A.toInt(), false)
                    btnConectar.text = "Desconectar"
                    txtTitulo.text = "Listo para presentar"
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

    private fun abrirSocket(dispositivo: BluetoothDevice): BluetoothSocket {
        try {
            val s = dispositivo.createRfcommSocketToServiceRecord(uuidSpp)
            s.connect()
            return s
        } catch (_: Exception) {
        }
        try {
            val s = dispositivo.createInsecureRfcommSocketToServiceRecord(uuidSpp)
            s.connect()
            return s
        } catch (_: Exception) {
        }
        val metodo = dispositivo.javaClass.getMethod("createRfcommSocket", Int::class.javaPrimitiveType)
        for (canal in 1..30) {
            runOnUiThread { txtEstado.text = "Buscando… canal $canal" }
            try {
                val s = metodo.invoke(dispositivo, canal) as BluetoothSocket
                s.connect()
                return s
            } catch (_: Exception) {
            }
        }
        throw Exception("sin conexion")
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
                if (actual in 1..titulos.size) txtTitulo.text = titulos[actual - 1]
                if (mostrarListaAlLlegar) {
                    mostrarListaAlLlegar = false
                    mostrarEjercicios()
                }
            }
            "ERROR" -> aviso(p.getOrElse(1) { "Error en la PC" })
        }
    }

    private fun actualizarEstado(p: List<String>) {
        val nuevoActual = p[1].toIntOrNull() ?: 0
        val nuevoTotal = p[2].toIntOrNull() ?: 0
        val ahoraCorre = p[3] == "1"
        val ahoraNegro = p[4] == "1"

        if (nuevoActual != actual || nuevoTotal != total) {
            val sube = nuevoActual >= actual
            actual = nuevoActual
            total = nuevoTotal
            txtDiapo.animate().alpha(0f).translationY(if (sube) -25f else 25f).setDuration(120).withEndAction {
                txtDiapo.text = if (actual > 0) "$actual / $total" else "– / $total"
                txtDiapo.translationY = if (sube) 25f else -25f
                txtDiapo.animate().alpha(1f).translationY(0f).setDuration(260)
                    .setInterpolator(DecelerateInterpolator()).start()
            }.start()
            val destino = if (total > 0 && actual > 0) actual.toFloat() / total else 0f
            barra.animate().scaleX(destino).setDuration(450).setInterpolator(DecelerateInterpolator()).start()
            val titulo = if (actual in 1..titulos.size) titulos[actual - 1] else if (ahoraCorre) "" else "Presentación detenida"
            txtTitulo.animate().alpha(0f).setDuration(120).withEndAction {
                txtTitulo.text = titulo
                txtTitulo.animate().alpha(1f).setDuration(250).start()
            }.start()
        }

        if (ahoraCorre && !corriendo) arrancarCrono()
        if (!ahoraCorre && corriendo) cronoActivo = false
        if (ahoraCorre != corriendo) {
            corriendo = ahoraCorre
            if (corriendo) {
                btnIniciar.text = "■  Terminar"
                btnIniciar.setBackgroundResource(R.drawable.bg_boton_rojo)
                btnIniciar.setTextColor(Color.WHITE)
            } else {
                btnIniciar.text = "▶︎  Iniciar"
                btnIniciar.setBackgroundResource(R.drawable.bg_boton)
                btnIniciar.setTextColor(0xFF1C2233.toInt())
            }
        }

        if (ahoraNegro != negro) {
            negro = ahoraNegro
            if (negro) {
                btnNegro.setBackgroundResource(R.drawable.bg_boton_oscuro)
                btnNegro.setTextColor(Color.WHITE)
                zonaTocar.setBackgroundResource(R.drawable.bg_tocar_negro)
                txtTocar.text = "Pantalla en negro"
            } else {
                btnNegro.setBackgroundResource(R.drawable.bg_boton)
                btnNegro.setTextColor(0xFF1C2233.toInt())
                zonaTocar.setBackgroundResource(R.drawable.bg_tocar)
                txtTocar.text = "Tocá para pasar"
            }
            zonaTocar.alpha = 0.6f
            zonaTocar.animate().alpha(1f).setDuration(350).start()
        }
    }

    private fun mostrarEjercicios() {
        if (titulos.isEmpty()) {
            aviso("La presentación no tiene diapositivas")
            return
        }
        val items = titulos.mapIndexed { i, t -> "${i + 1}.  $t" }
        mostrarHoja("Ir a…", "Elegí la diapositiva o el ejercicio", items, actual - 1) { i ->
            enviar("IR|${i + 1}")
        }
    }

    private fun mostrarHoja(titulo: String, sub: String, items: List<String>, marcado: Int, alElegir: (Int) -> Unit) {
        val dialogo = Dialog(this)
        dialogo.requestWindowFeature(Window.FEATURE_NO_TITLE)
        val vista = layoutInflater.inflate(R.layout.hoja_ejercicios, null)
        val textos = (vista as LinearLayout)
        (textos.getChildAt(1) as TextView).text = titulo
        (textos.getChildAt(2) as TextView).text = sub
        val lista = vista.findViewById<ListView>(R.id.lista)
        val dp = resources.displayMetrics.density

        lista.adapter = object : BaseAdapter() {
            override fun getCount() = items.size
            override fun getItem(position: Int) = items[position]
            override fun getItemId(position: Int) = position.toLong()
            override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
                val tv = (convertView as? TextView) ?: TextView(this@MainActivity).apply {
                    setPadding((16 * dp).toInt(), (14 * dp).toInt(), (16 * dp).toInt(), (14 * dp).toInt())
                    textSize = 16f
                    maxLines = 2
                }
                tv.text = items[position]
                if (position == marcado) {
                    tv.setBackgroundResource(R.drawable.bg_item_actual)
                    tv.setTextColor(Color.WHITE)
                } else {
                    tv.setBackgroundResource(R.drawable.bg_item)
                    tv.setTextColor(0xFF1C2233.toInt())
                }
                return tv
            }
        }
        lista.setOnItemClickListener { _, _, pos, _ ->
            alElegir(pos)
            dialogo.dismiss()
        }

        dialogo.setContentView(vista)
        dialogo.window?.let { w ->
            w.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            w.setGravity(Gravity.BOTTOM)
            val alto = (resources.displayMetrics.heightPixels * 0.7f).toInt()
            w.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            w.setDimAmount(0.35f)
            lista.layoutParams.height = if (items.size > 6) alto - (120 * dp).toInt() else ViewGroup.LayoutParams.WRAP_CONTENT
        }
        dialogo.show()
        if (marcado > 2) lista.setSelection(marcado - 2)
        vista.translationY = 800f
        vista.animate().translationY(0f).setDuration(350).setInterpolator(DecelerateInterpolator(2f)).start()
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
        cambiarEstado("Desconectado", 0xFFFF5C7A.toInt(), false)
        btnConectar.text = "Conectar"
    }

    private fun arrancarCrono() {
        inicioCrono = SystemClock.elapsedRealtime()
        cronoActivo = true
        handler.removeCallbacks(tick)
        handler.post(tick)
    }

    private fun reiniciarCrono() {
        inicioCrono = SystemClock.elapsedRealtime()
        txtTiempo.text = "00:00"
        txtTiempo.animate().scaleX(1.15f).scaleY(1.15f).setDuration(120).withEndAction {
            txtTiempo.animate().scaleX(1f).scaleY(1f).setDuration(200).start()
        }.start()
    }

    private fun aviso(texto: String) {
        Toast.makeText(this, texto, Toast.LENGTH_SHORT).show()
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (socket != null) {
            if (keyCode == KeyEvent.KEYCODE_VOLUME_UP) {
                animarFlecha(1)
                enviar("SIG")
                return true
            }
            if (keyCode == KeyEvent.KEYCODE_VOLUME_DOWN) {
                animarFlecha(-1)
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
