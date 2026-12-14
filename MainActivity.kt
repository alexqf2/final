package com.kiaplay

import android.app.Activity
import android.app.AlertDialog
import android.bluetooth.BluetoothAdapter
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.GradientDrawable
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.media.AudioManager
import android.net.Uri
import android.net.wifi.WifiManager
import android.os.Bundle
import android.os.Handler
import android.os.SystemClock
import android.provider.Settings
import android.text.format.Formatter
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.Window
import android.view.WindowManager
import android.widget.Button
import android.widget.FrameLayout
import android.widget.GridLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import com.kiaplay.bridge.KiaPlayAirPlayBridge
import com.kiaplay.bridge.KiaPlayUiCallbacks
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.PrintWriter
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.URLDecoder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : Activity(), LocationListener, KiaPlayUiCallbacks {

    companion object {
        private const val REQ_PICK_BG = 101
        private const val SERVER_PORT = 8765
    }

    private lateinit var rootLayout: LinearLayout
    private lateinit var leftDock: LinearLayout
    private lateinit var canvasLayout: FrameLayout
    private lateinit var tvDockClock: TextView
    private lateinit var tvStatus: TextView
    private lateinit var btnEdit: Button
    private lateinit var btnBg: Button
    private lateinit var btnAdd: Button
    private lateinit var btnConn: Button
    private lateinit var airPlayBridge: KiaPlayAirPlayBridge

    private var editMode = false
    private var bgIndex = 0
    private var customBgPath: String? = null
    private val backgroundGradients = arrayOf(
        intArrayOf(Color.parseColor("#090D16"), Color.parseColor("#1D2B4F"), Color.parseColor("#3B2618")),
        intArrayOf(Color.parseColor("#0B1120"), Color.parseColor("#1E3A8A"), Color.parseColor("#0F172A")),
        intArrayOf(Color.parseColor("#111827"), Color.parseColor("#312E81"), Color.parseColor("#1E1B4B")),
        intArrayOf(Color.parseColor("#050811"), Color.parseColor("#134E4A"), Color.parseColor("#0F172A")),
        intArrayOf(Color.parseColor("#000000"), Color.parseColor("#111827"), Color.parseColor("#000000"))
    )

    private var currentTitle = "Sin canción activa"
    private var currentArtist = "Conecta tu iPhone por BT o Wi-Fi"
    private var isPlaying = false
    private var currentArt: Bitmap? = null
    private var nowPlaying: NowPlayingSource? = null
    private var avisoListenerMostrado = false

    private var currentSpeedKmh = 0
    private var localIpAddress = "Sin Wi-Fi"
    private var serverSocket: ServerSocket? = null
    @Volatile private var serverRunning = false

    private val handler = Handler()
    private val uiRefreshRunnable = object : Runnable {
        override fun run() {
            actualizarIpLocal()
            actualizarWidgetsDinamicos()
            handler.postDelayed(this, 1000L)
        }
    }

    private val mediaReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent == null) return
            val track = intent.getStringExtra("track")
            val artist = intent.getStringExtra("artist")
            val playing = intent.getBooleanExtra("playing", isPlaying)
            if (!track.isNullOrEmpty()) {
                currentTitle = track
                currentArtist = artist ?: "Desconocido"
            }
            isPlaying = playing
            actualizarWidgetsDinamicos()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requestWindowFeature(Window.FEATURE_NO_TITLE)
        window.addFlags(
            WindowManager.LayoutParams.FLAG_FULLSCREEN or
                WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
        )

        rootLayout = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.MATCH_PARENT
            )
        }

        leftDock = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setBackgroundColor(Color.parseColor("#B8090D16"))
            setPadding(8, 10, 8, 10)
            layoutParams = LinearLayout.LayoutParams(
                118,
                LinearLayout.LayoutParams.MATCH_PARENT
            )
        }

        tvDockClock = TextView(this).apply {
            text = "19:18"
            setTextColor(Color.WHITE)
            textSize = 18f
            gravity = Gravity.CENTER
        }

        tvStatus = TextView(this).apply {
            text = "KiaPlay"
            setTextColor(Color.parseColor("#93C5FD"))
            textSize = 10f
            gravity = Gravity.CENTER
            setPadding(0, 2, 0, 8)
        }

        btnConn = crearBotonDock("BT/Wi-Fi") { mostrarDialogoConexiones() }
        btnAdd = crearBotonDock("+ Widget") { mostrarSelectorWidgets() }
        btnBg = crearBotonDock("Fondo") { mostrarOpcionesFondo() }
        btnEdit = crearBotonDock("Editar") {
            editMode = !editMode
            btnEdit.text = if (editMode) "Listo" else "Editar"
            tvStatus.text = if (editMode) "Modo Edición" else "$localIpAddress:$SERVER_PORT"
            actualizarControlesEdicion()
        }

        val spacer = View(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
        }

        leftDock.addView(tvDockClock)
        leftDock.addView(tvStatus)
        leftDock.addView(btnConn)
        leftDock.addView(btnAdd)
        leftDock.addView(btnBg)
        leftDock.addView(spacer)
        leftDock.addView(btnEdit)

        canvasLayout = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                0,
                LinearLayout.LayoutParams.MATCH_PARENT,
                1f
            )
        }

        rootLayout.addView(leftDock)
        rootLayout.addView(canvasLayout)
        setContentView(rootLayout)

        airPlayBridge = KiaPlayAirPlayBridge(this)

        cargarEstado()
        aplicarFondoActual()
        registrarReceptoresMedia()
        iniciarNowPlaying()
        iniciarGps()
        actualizarIpLocal()
        iniciarServidorWifi()
        ocultarNavegacion()

        handler.post(uiRefreshRunnable)
    }

    private fun crearBotonDock(texto: String, onClick: () -> Unit): Button {
        return Button(this).apply {
            text = texto
            textSize = 10f
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.parseColor("#26334D"))
            val lp = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
            lp.topMargin = 6
            layoutParams = lp
            setPadding(4, 10, 4, 10)
            setOnClickListener { onClick() }
        }
    }

    private fun mostrarSelectorWidgets() {
        val opciones = arrayOf(
            "Música (Carátula + Controles)",
            "Reloj y Fecha",
            "Velocímetro GPS",
            "Enlace Teléfono / Carro",
            "Grilla Apps Estilo CarPlay"
        )
        val tipos = arrayOf("MUSICA", "RELOJ", "GPS", "ENLACE", "APPS")

        AlertDialog.Builder(this)
            .setTitle("Añadir Widget")
            .setItems(opciones) { _, which ->
                val count = canvasLayout.childCount
                val left = 18 + ((count * 28) % 160)
                val top = 18 + ((count * 32) % 120)
                val w = if (tipos[which] == "APPS") 560 else if (tipos[which] == "MUSICA") 420 else 260
                val h = if (tipos[which] == "APPS") 310 else if (tipos[which] == "MUSICA") 200 else 135
                agregarWidget(tipos[which], left, top, w, h)
                guardarEstado()
            }
            .show()
    }

    private fun agregarWidget(tipo: String, x: Int, y: Int, w: Int, h: Int) {
        val cardBg = GradientDrawable().apply {
            setColor(Color.parseColor("#B8111827"))
            cornerRadius = 18f
        }

        val card = FrameLayout(this).apply {
            tag = tipo
            background = cardBg
            setPadding(14, 12, 14, 12)
            layoutParams = FrameLayout.LayoutParams(w, h).apply {
                leftMargin = x
                topMargin = y
            }
        }

        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        }

        val header = TextView(this).apply {
            text = when (tipo) {
                "MUSICA" -> "REPRODUCIENDO"
                "RELOJ" -> "HORA / FECHA"
                "GPS" -> "VELOCIDAD GPS"
                "ENLACE" -> "CONEXIÓN AUTO / IPHONE"
                else -> "ACCESOS RÁPIDOS"
            }
            setTextColor(Color.parseColor("#60A5FA"))
            textSize = 11f
        }
        content.addView(header)

        when (tipo) {
            "MUSICA" -> construirContenidoMusica(content)
            "APPS" -> construirContenidoApps(content)
            else -> {
                val detail = TextView(this).apply {
                    tag = "detail"
                    text = "--"
                    setTextColor(Color.WHITE)
                    textSize = if (tipo == "RELOJ" || tipo == "GPS") 22f else 13f
                    setPadding(0, 8, 0, 0)
                }
                content.addView(detail)
            }
        }

        val btnDelete = TextView(this).apply {
            text = "✕"
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.parseColor("#B91C1C"))
            setPadding(12, 4, 12, 4)
            textSize = 12f
            visibility = if (editMode) View.VISIBLE else View.GONE
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.TOP or Gravity.END
            )
            setOnClickListener {
                canvasLayout.removeView(card)
                guardarEstado()
            }
        }

        val resizeHandle = TextView(this).apply {
            text = "◢"
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.parseColor("#4B5563"))
            setPadding(10, 4, 10, 4)
            textSize = 12f
            visibility = if (editMode) View.VISIBLE else View.GONE
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM or Gravity.END
            )
        }

        var startRawX = 0f
        var startRawY = 0f
        var startW = w
        var startH = h

        resizeHandle.setOnTouchListener { _, event ->
            if (!editMode) return@setOnTouchListener false
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    startRawX = event.rawX
                    startRawY = event.rawY
                    startW = card.width
                    startH = card.height
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val newW = Math.max(180, startW + (event.rawX - startRawX).toInt())
                    val newH = Math.max(110, startH + (event.rawY - startRawY).toInt())
                    val lp = card.layoutParams as FrameLayout.LayoutParams
                    lp.width = newW
                    lp.height = newH
                    card.layoutParams = lp
                    true
                }
                MotionEvent.ACTION_UP -> {
                    guardarEstado()
                    true
                }
                else -> false
            }
        }

        var dragOffsetX = 0f
        var dragOffsetY = 0f

        card.setOnTouchListener { v, event ->
            if (!editMode) return@setOnTouchListener false
            val lp = v.layoutParams as FrameLayout.LayoutParams
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    v.bringToFront()
                    dragOffsetX = event.rawX - lp.leftMargin
                    dragOffsetY = event.rawY - lp.topMargin
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    lp.leftMargin = Math.max(0, (event.rawX - dragOffsetX).toInt())
                    lp.topMargin = Math.max(0, (event.rawY - dragOffsetY).toInt())
                    v.layoutParams = lp
                    true
                }
                MotionEvent.ACTION_UP -> {
                    guardarEstado()
                    true
                }
                else -> false
            }
        }

        card.addView(content)
        card.addView(btnDelete)
        card.addView(resizeHandle)
        canvasLayout.addView(card)
        actualizarWidgetsDinamicos()
    }

    private fun construirContenidoMusica(container: LinearLayout) {
        val topRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 6, 0, 6)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
        }

        val ivCover = ImageView(this).apply {
            tag = "cover"
            setBackgroundColor(Color.parseColor("#1DB954"))
            setImageResource(android.R.drawable.ic_media_play)
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            layoutParams = LinearLayout.LayoutParams(76, 76)
        }

        val infoCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(12, 0, 0, 0)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }

        val tvSong = TextView(this).apply {
            tag = "song_title"
            text = currentTitle
            setTextColor(Color.WHITE)
            textSize = 14f
            maxLines = 2
        }

        val tvArtist = TextView(this).apply {
            tag = "song_artist"
            text = currentArtist
            setTextColor(Color.parseColor("#CBD5E1"))
            textSize = 12f
            maxLines = 1
        }

        infoCol.addView(tvSong)
        infoCol.addView(tvArtist)
        topRow.addView(ivCover)
        topRow.addView(infoCol)

        val controlsRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }

        val btnPrev = crearBotonMedia("|<") { enviarComandoMedia(KeyEvent.KEYCODE_MEDIA_PREVIOUS) }
        val btnPlay = crearBotonMedia("Play / Pausa") {
            isPlaying = !isPlaying
            enviarComandoMedia(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)
            actualizarWidgetsDinamicos()
        }
        val btnNext = crearBotonMedia(">|") { enviarComandoMedia(KeyEvent.KEYCODE_MEDIA_NEXT) }

        controlsRow.addView(btnPrev)
        controlsRow.addView(btnPlay)
        controlsRow.addView(btnNext)

        container.addView(topRow)
        container.addView(controlsRow)
    }

    private fun crearBotonMedia(label: String, onClick: () -> Unit): Button {
        return Button(this).apply {
            text = label
            textSize = 11f
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.parseColor("#2563EB"))
            val lp = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            lp.setMargins(4, 0, 4, 0)
            layoutParams = lp
            setOnClickListener { if (!editMode) onClick() }
        }
    }

    private fun construirContenidoApps(container: LinearLayout) {
        val grid = GridLayout(this).apply {
            columnCount = 4
            rowCount = 2
            setPadding(0, 8, 0, 0)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
        }

        val tiles = listOf(
            Triple("CarPlay", Color.parseColor("#22C55E")) { abrirCarPlay() },
            Triple("Maps", Color.parseColor("#3B82F6")) { abrirAppPorNombre("maps") },
            Triple("Música", Color.parseColor("#1DB954")) { abrirAppPorNombre("spotify") },
            Triple("YouTube", Color.parseColor("#EF4444")) { abrirAppPorNombre("youtube") },
            Triple("BT / Wi-Fi", Color.parseColor("#0EA5E9")) { startActivity(Intent(Settings.ACTION_WIFI_SETTINGS)) },
            Triple("Ajustes", Color.parseColor("#64748B")) { startActivity(Intent(Settings.ACTION_SETTINGS)) },
            Triple("GPS", Color.parseColor("#F59E0B")) { iniciarGps() },
            Triple("Todas", Color.parseColor("#8B5CF6")) { mostrarCajonApps() }
        )

        for ((label, colorInt, action) in tiles) {
            val tile = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                val bg = GradientDrawable().apply {
                    setColor(colorInt)
                    cornerRadius = 16f
                }
                background = bg
                val lp = GridLayout.LayoutParams().apply {
                    width = 0
                    height = 0
                    columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f)
                    rowSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f)
                    setMargins(6, 6, 6, 6)
                }
                layoutParams = lp
                setOnClickListener { if (!editMode) action() }
            }

            val tvTile = TextView(this).apply {
                text = label
                setTextColor(Color.WHITE)
                textSize = 12f
                gravity = Gravity.CENTER
            }
            tile.addView(tvTile)
            grid.addView(tile)
        }

        container.addView(grid)
    }

    private fun abrirAppPorNombre(keyword: String) {
        val pm = packageManager
        val intent = Intent(Intent.ACTION_MAIN, null).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
        }
        val match = pm.queryIntentActivities(intent, 0).firstOrNull {
            val title = it.loadLabel(pm).toString().lowercase(Locale.getDefault())
            val pkg = it.activityInfo.packageName.lowercase(Locale.getDefault())
            title.contains(keyword) || pkg.contains(keyword)
        }
        if (match != null) {
            pm.getLaunchIntentForPackage(match.activityInfo.packageName)?.let { startActivity(it) }
        } else {
            mostrarCajonApps()
        }
    }

    private fun mostrarCajonApps() {
        val pm = packageManager
        val intent = Intent(Intent.ACTION_MAIN, null).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
        }
        val apps = pm.queryIntentActivities(intent, 0)
            .sortedBy { it.loadLabel(pm).toString().lowercase(Locale.getDefault()) }

        val nombres = apps.map { it.loadLabel(pm).toString() }.toTypedArray()

        AlertDialog.Builder(this)
            .setTitle("Aplicaciones instaladas")
            .setItems(nombres) { _, which ->
                val pkg = apps[which].activityInfo.packageName
                val launch = pm.getLaunchIntentForPackage(pkg)
                if (launch != null) startActivity(launch)
            }
            .show()
    }

    private fun actualizarControlesEdicion() {
        for (i in 0 until canvasLayout.childCount) {
            val card = canvasLayout.getChildAt(i) as? FrameLayout ?: continue
            for (j in 0 until card.childCount) {
                val child = card.getChildAt(j)
                if (child is TextView && (child.text == "✕" || child.text == "◢")) {
                    child.visibility = if (editMode) View.VISIBLE else View.GONE
                }
            }
        }
    }

    private fun actualizarWidgetsDinamicos() {
        val horaCorta = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())
        val hora = SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date())
        val fecha = SimpleDateFormat("dd/MM/yyyy", Locale.getDefault()).format(Date())
        val btAdapter = BluetoothAdapter.getDefaultAdapter()
        val btEstado = if (btAdapter != null && btAdapter.isEnabled) "BT Activo" else "BT Apagado"

        tvDockClock.text = horaCorta
        if (!editMode) {
            tvStatus.text = if (localIpAddress == "Sin Wi-Fi") "Sin Wi-Fi" else "$localIpAddress:$SERVER_PORT"
        }

        for (i in 0 until canvasLayout.childCount) {
            val card = canvasLayout.getChildAt(i) as? FrameLayout ?: continue
            when (card.tag) {
                "RELOJ" -> {
                    card.findViewWithTag<TextView>("detail")?.text = "$hora\n$fecha"
                }
                "GPS" -> {
                    card.findViewWithTag<TextView>("detail")?.text = "$currentSpeedKmh km/h"
                }
                "ENLACE" -> {
                    card.findViewWithTag<TextView>("detail")?.text =
                        "$btEstado\nWi-Fi IP: $localIpAddress:$SERVER_PORT"
                }
                "MUSICA" -> {
                    card.findViewWithTag<TextView>("song_title")?.text = currentTitle
                    card.findViewWithTag<TextView>("song_artist")?.text = currentArtist
                    val iv = card.findViewWithTag<ImageView>("cover")
                    if (currentArt != null) {
                        iv?.setImageBitmap(currentArt)
                    }
                }
            }
        }
    }

    private fun enviarComandoMedia(keyCode: Int) {
        // Primero a la app que está sonando (p. ej. DiPlay en segundo plano); si no hay, tecla global.
        if (nowPlaying?.send(keyCode) == true) return
        val audioManager = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val eventTime = SystemClock.uptimeMillis()
        val downEvent = KeyEvent(eventTime, eventTime, KeyEvent.ACTION_DOWN, keyCode, 0)
        val upEvent = KeyEvent(eventTime, eventTime, KeyEvent.ACTION_UP, keyCode, 0)
        audioManager.dispatchMediaKeyEvent(downEvent)
        audioManager.dispatchMediaKeyEvent(upEvent)
    }

    private fun registrarReceptoresMedia() {
        val filter = IntentFilter().apply {
            addAction("com.android.music.metachanged")
            addAction("com.android.music.playstatechanged")
            addAction("com.spotify.music.metadatachanged")
            addAction("com.spotify.music.playbackstatechanged")
        }
        registerReceiver(mediaReceiver, filter)
    }

    private fun mostrarDialogoConexiones() {
        actualizarIpLocal()
        val msg = """
1. Teléfono -> Tablet (Hotspot / Wi-Fi):
- Activa Zona Wi-Fi en la tablet y conecta tu iPhone.
- IP local de la tablet: http://$localIpAddress:$SERVER_PORT
- Envía canción/artista a:
              http://$localIpAddress:$SERVER_PORT/?title=Cancion&artist=Artista

2. Tablet -> Carro (Audio):
- Empareja el Bluetooth de la tablet con el radio del carro (o usa cable AUX).
        """.trimIndent()

        AlertDialog.Builder(this)
            .setTitle("Enlace iPhone -> Tablet -> Carro")
            .setMessage(msg)
            .setPositiveButton("Ajustes Bluetooth") { _, _ ->
                startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS))
            }
            .setNeutralButton("Ajustes Wi-Fi") { _, _ ->
                startActivity(Intent(Settings.ACTION_WIFI_SETTINGS))
            }
            .setNegativeButton("Cerrar", null)
            .show()
    }

    private fun actualizarIpLocal() {
        var ipEncontrada: String? = null
        try {
            val interfaces = NetworkInterface.getNetworkInterfaces()
            while (interfaces != null && interfaces.hasMoreElements()) {
                val intf = interfaces.nextElement()
                if (!intf.isUp || intf.isLoopback) continue
                val addrs = intf.inetAddresses
                while (addrs.hasMoreElements()) {
                    val addr = addrs.nextElement()
                    val host = addr.hostAddress ?: continue
                    if (!addr.isLoopbackAddress && host.indexOf(':') < 0) {
                        if (host.startsWith("192.168.") || host.startsWith("172.") || host.startsWith("10.")) {
                            ipEncontrada = host
                            break
                        }
                        if (ipEncontrada == null) {
                            ipEncontrada = host
                        }
                    }
                }
                if (ipEncontrada != null) break
            }
        } catch (_: Exception) {
        }

        if (ipEncontrada.isNullOrEmpty()) {
            try {
                val wm = applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
                val ipInt = wm.connectionInfo.ipAddress
                if (ipInt != 0) ipEncontrada = Formatter.formatIpAddress(ipInt)
            } catch (_: Exception) {
            }
        }

        localIpAddress = ipEncontrada ?: "Sin Wi-Fi"
    }

    private fun iniciarServidorWifi() {
        if (serverRunning) return
        serverRunning = true
        Thread {
            try {
                serverSocket = ServerSocket(SERVER_PORT)
                while (serverRunning) {
                    val client = serverSocket?.accept() ?: break
                    try {
                        val reader = BufferedReader(InputStreamReader(client.getInputStream()))
                        val requestLine = reader.readLine() ?: ""
                        procesarPeticionHttp(requestLine)

                        val out = PrintWriter(client.getOutputStream(), true)
                        out.print("HTTP/1.1 200 OK\r\nContent-Type: text/plain\r\n\r\nOK KiaPlay")
                        out.flush()
                    } catch (_: Exception) {
                    } finally {
                        client.close()
                    }
                }
            } catch (_: Exception) {
            }
        }.start()
    }

    private fun procesarPeticionHttp(requestLine: String) {
        val parts = requestLine.split(" ")
        if (parts.size < 2) return
        val uri = Uri.parse("http://localhost" + parts[1])
        val title = uri.getQueryParameter("title")
        val artist = uri.getQueryParameter("artist")
        val cmd = uri.getQueryParameter("cmd")

        handler.post {
            if (!title.isNullOrEmpty()) {
                currentTitle = URLDecoder.decode(title, "UTF-8")
                currentArtist = if (!artist.isNullOrEmpty()) URLDecoder.decode(artist, "UTF-8") else "iPhone"
                isPlaying = true
            }
            when (cmd) {
                "play" -> enviarComandoMedia(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)
                "next" -> enviarComandoMedia(KeyEvent.KEYCODE_MEDIA_NEXT)
                "prev" -> enviarComandoMedia(KeyEvent.KEYCODE_MEDIA_PREVIOUS)
            }
            actualizarWidgetsDinamicos()
            for (i in 0 until canvasLayout.childCount) {
                val card = canvasLayout.getChildAt(i)
                card.findViewWithTag<TextView>("song_title")?.text = currentTitle
                card.findViewWithTag<TextView>("song_artist")?.text = currentArtist
                card.requestLayout()
                card.invalidate()
            }
            canvasLayout.requestLayout()
            canvasLayout.invalidate()
        }
    }

    private fun mostrarOpcionesFondo() {
        val opciones = arrayOf("Cambiar degradado de tema", "Elegir imagen de galería", "Quitar imagen")
        AlertDialog.Builder(this)
            .setTitle("Personalizar Fondo")
            .setItems(opciones) { _, which ->
                when (which) {
                    0 -> {
                        customBgPath = null
                        bgIndex = (bgIndex + 1) % backgroundGradients.size
                        aplicarFondoActual()
                        guardarEstado()
                    }
                    1 -> {
                        val pick = Intent(Intent.ACTION_PICK).apply { type = "image/*" }
                        startActivityForResult(pick, REQ_PICK_BG)
                    }
                    2 -> {
                        customBgPath = null
                        aplicarFondoActual()
                        guardarEstado()
                    }
                }
            }
            .show()
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQ_PICK_BG && resultCode == RESULT_OK && data?.data != null) {
            customBgPath = data.data.toString()
            aplicarFondoActual()
            guardarEstado()
        }
    }

    private fun aplicarFondoActual() {
        val path = customBgPath
        if (!path.isNullOrEmpty()) {
            try {
                val uri = Uri.parse(path)
                val opts = BitmapFactory.Options().apply { inSampleSize = 2 }
                val stream = contentResolver.openInputStream(uri)
                val bmp = BitmapFactory.decodeStream(stream, null, opts)
                stream?.close()
                if (bmp != null) {
                    rootLayout.background = BitmapDrawable(resources, bmp)
                    return
                }
            } catch (_: Exception) {
            }
        }
        val grad = GradientDrawable(
            GradientDrawable.Orientation.TL_BR,
            backgroundGradients[bgIndex]
        )
        rootLayout.background = grad
    }

    private fun iniciarGps() {
        try {
            val lm = getSystemService(Context.LOCATION_SERVICE) as LocationManager
            if (lm.isProviderEnabled(LocationManager.GPS_PROVIDER)) {
                lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1500L, 2f, this)
            }
        } catch (_: Exception) {
        }
    }

    override fun onLocationChanged(location: Location) {
        currentSpeedKmh = if (location.hasSpeed()) (location.speed * 3.6f).toInt() else 0
    }

    override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}
    override fun onProviderEnabled(provider: String) {}
    override fun onProviderDisabled(provider: String) {}

    override fun onConnectionChanged(connected: Boolean, deviceName: String) {
        if (!editMode) {
            tvStatus.text = if (connected) {
                "$deviceName | $localIpAddress:$SERVER_PORT"
            } else {
                if (localIpAddress == "Sin Wi-Fi") "Sin Wi-Fi" else "$localIpAddress:$SERVER_PORT"
            }
        }
        if (!connected && !isPlaying) {
            currentArtist = "Conecta tu iPhone por BT o Wi-Fi"
        }
        actualizarWidgetsDinamicos()
    }

    override fun onAudioStateChanged(playing: Boolean, detail: String) {
        isPlaying = playing
        if (playing) {
            if (currentTitle == "Sin canción activa") {
                currentTitle = "Audio iPhone activo"
            }
            currentArtist = detail
        } else if (currentTitle == "Audio iPhone activo") {
            currentTitle = "Sin canción activa"
            currentArtist = "Conecta tu iPhone por BT o Wi-Fi"
        }
        actualizarWidgetsDinamicos()
    }

    override fun onRemoteCommand(type: String, params: Map<String, Any?>) {
        when (type.lowercase(Locale.getDefault())) {
            "play", "toggleplaypause", "playpause" -> {
                isPlaying = !isPlaying
                enviarComandoMedia(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)
                actualizarWidgetsDinamicos()
            }
            "pause", "stop" -> {
                isPlaying = false
                enviarComandoMedia(KeyEvent.KEYCODE_MEDIA_PAUSE)
                actualizarWidgetsDinamicos()
            }
            "nexttrack", "next" -> {
                enviarComandoMedia(KeyEvent.KEYCODE_MEDIA_NEXT)
            }
            "prevtrack", "previous", "prev" -> {
                enviarComandoMedia(KeyEvent.KEYCODE_MEDIA_PREVIOUS)
            }
        }
    }

    private fun guardarEstado() {
        val prefs = getSharedPreferences("kiaplay_prefs", Context.MODE_PRIVATE)
        val sb = StringBuilder()
        for (i in 0 until canvasLayout.childCount) {
            val card = canvasLayout.getChildAt(i) as? FrameLayout ?: continue
            val lp = card.layoutParams as FrameLayout.LayoutParams
            val tipo = card.tag?.toString() ?: "RELOJ"
            if (sb.isNotEmpty()) sb.append(";")
            sb.append("$tipo,${lp.leftMargin},${lp.topMargin},${lp.width},${lp.height}")
        }
        prefs.edit()
            .putInt("bg_index", bgIndex)
            .putString("custom_bg", customBgPath)
            .putString("widgets_data", sb.toString())
            .apply()
    }

    private fun cargarEstado() {
        val prefs = getSharedPreferences("kiaplay_prefs", Context.MODE_PRIVATE)
        bgIndex = prefs.getInt("bg_index", 0).coerceIn(0, backgroundGradients.size - 1)
        customBgPath = prefs.getString("custom_bg", null)
        val saved = prefs.getString("widgets_data", null)
        canvasLayout.removeAllViews()

        if (saved.isNullOrEmpty()) {
            agregarWidget("APPS", 16, 16, 470, 290)
            agregarWidget("MUSICA", 502, 16, 360, 185)
            agregarWidget("RELOJ", 502, 214, 175, 92)
            agregarWidget("GPS", 687, 214, 175, 92)
        } else {
            val items = saved.split(";")
            for (item in items) {
                val parts = item.split(",")
                if (parts.size == 5) {
                    agregarWidget(
                        parts[0],
                        parts[1].toIntOrNull() ?: 16,
                        parts[2].toIntOrNull() ?: 16,
                        parts[3].toIntOrNull() ?: 260,
                        parts[4].toIntOrNull() ?: 140
                    )
                }
            }
        }
    }

    // ---- Música del iPhone: se lee lo que publique DiPlay (u otro reproductor) en segundo plano ----

    /** Abre DiPlay para conectar el iPhone. Luego pulsa Home: KiaPlay vuelve al frente y DiPlay sigue conectado. */
    private fun abrirCarPlay() {
        abrirAppPorNombre("diplay")
    }

    private fun listenerActivo(): Boolean {
        val habilitados = Settings.Secure.getString(contentResolver, "enabled_notification_listeners")
            ?: return false
        return habilitados.contains(packageName)
    }

    private fun abrirAjustesAccesoNotificaciones() {
        try {
            startActivity(Intent("android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS"))
        } catch (_: Exception) {
            startActivity(Intent(Settings.ACTION_SECURITY_SETTINGS))
        }
    }

    private fun iniciarNowPlaying() {
        if (nowPlaying?.activo == true) return
        if (!listenerActivo()) {
            currentTitle = "Sin canción activa"
            currentArtist = "Activa KiaPlay en Acceso a notificaciones"
            actualizarWidgetsDinamicos()
            if (!avisoListenerMostrado) {
                avisoListenerMostrado = true
                AlertDialog.Builder(this)
                    .setTitle("Mostrar la música que suena")
                    .setMessage(
                        "Para ver título, carátula y botones de la música (por ejemplo la del iPhone vía DiPlay), " +
                            "activa KiaPlay en \"Acceso a notificaciones\"."
                    )
                    .setPositiveButton("Abrir ajustes") { _, _ -> abrirAjustesAccesoNotificaciones() }
                    .setNegativeButton("Luego", null)
                    .show()
            }
            return
        }
        val np = NowPlayingSource(this) { title, artist, art, playing ->
            if (title.isNullOrEmpty() && !playing) {
                currentTitle = "Sin canción activa"
                currentArtist = "Conecta tu iPhone por BT o Wi-Fi"
                currentArt = null
            } else {
                if (!title.isNullOrEmpty()) {
                    currentTitle = title
                    currentArtist = if (artist.isNullOrEmpty()) "iPhone" else artist
                }
                if (art != null) currentArt = art
            }
            isPlaying = playing
            actualizarWidgetsDinamicos()
        }
        if (np.start()) nowPlaying = np
    }

    override fun onResume() {
        super.onResume()
        // Si el usuario acaba de activar el acceso a notificaciones, se engancha aquí.
        iniciarNowPlaying()
    }

    private fun ocultarNavegacion() {
        window.decorView.systemUiVisibility =
            View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_FULLSCREEN
    }

    override fun onDestroy() {
        super.onDestroy()
        nowPlaying?.stop()
        serverRunning = false
        try { serverSocket?.close() } catch (_: Exception) {}
        try { unregisterReceiver(mediaReceiver) } catch (_: Exception) {}
        handler.removeCallbacks(uiRefreshRunnable)
    }
}
