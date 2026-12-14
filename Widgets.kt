package com.kiaplay

import android.Manifest
import android.app.AlertDialog
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Bundle
import android.provider.Settings
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.*

fun Context.dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

/** Base de todos los widgets. onStart/onStop se llaman cuando la app entra/sale de pantalla. */
abstract class KiaWidget(ctx: Context) : FrameLayout(ctx) {
    open fun onStart() {}
    open fun onStop() {}
}

object WidgetFactory {
    val types = linkedMapOf(
        "clock" to "Reloj",
        "music" to "Música",
        "speed" to "Velocidad (GPS)",
        "apps" to "Apps"
    )

    fun create(ctx: Context, type: String): KiaWidget = when (type) {
        "clock" -> ClockWidget(ctx)
        // Las sesiones de medios solo existen desde Android 5.0; en 4.4 se usa la versión simple.
        "music" -> if (android.os.Build.VERSION.SDK_INT >= 21) MusicWidget(ctx) else MusicWidgetLite(ctx)
        "speed" -> SpeedWidget(ctx)
        else -> AppsWidget(ctx)
    }
}

private fun label(ctx: Context, sp: Float, bold: Boolean = false) = TextView(ctx).apply {
    setTextColor(Color.WHITE)
    setTextSize(TypedValue.COMPLEX_UNIT_SP, sp)
    gravity = Gravity.CENTER
    typeface = if (bold) Typeface.DEFAULT_BOLD else Typeface.create("sans-serif-light", Typeface.NORMAL)
}

// ---------------------------------------------------------------- Reloj
class ClockWidget(ctx: Context) : KiaWidget(ctx) {
    init {
        val col = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER }
        val time = TextClock(ctx).apply {
            format24Hour = "HH:mm"; format12Hour = "HH:mm"
            setTextColor(Color.WHITE); setTextSize(TypedValue.COMPLEX_UNIT_SP, 64f)
            typeface = Typeface.create("sans-serif-light", Typeface.NORMAL)
            gravity = Gravity.CENTER
        }
        val date = TextClock(ctx).apply {
            format24Hour = "EEEE d 'de' MMMM"; format12Hour = "EEEE d 'de' MMMM"
            setTextColor(0xFFB0B8C0.toInt()); setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
            gravity = Gravity.CENTER
        }
        col.addView(time); col.addView(date)
        addView(col, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
    }
}

// ---------------------------------------------------------------- Velocidad
class SpeedWidget(ctx: Context) : KiaWidget(ctx), LocationListener {
    private val value = label(ctx, 72f, true).apply { text = "--" }
    private val unit = label(ctx, 18f).apply { text = "km/h"; setTextColor(0xFFB0B8C0.toInt()) }
    private val lm = ctx.getSystemService(Context.LOCATION_SERVICE) as LocationManager

    init {
        val col = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER }
        col.addView(value); col.addView(unit)
        addView(col, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
    }

    override fun onStart() {
        if (android.os.Build.VERSION.SDK_INT >= 23 &&
            context.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            value.text = "GPS"; unit.text = "sin permiso"; return
        }
        try {
            lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1000L, 0f, this)
        } catch (e: Exception) { unit.text = "GPS no disponible" }
    }

    override fun onStop() { try { lm.removeUpdates(this) } catch (e: Exception) {} }

    override fun onLocationChanged(l: Location) {
        value.text = if (l.hasSpeed()) Math.round(l.speed * 3.6f).toString() else "--"
        unit.text = "km/h"
    }
    @Suppress("DEPRECATION", "OVERRIDE_DEPRECATION")
    override fun onStatusChanged(p: String?, s: Int, e: Bundle?) {}
    override fun onProviderEnabled(p: String) {}
    override fun onProviderDisabled(p: String) {}
}

// ---------------------------------------------------------------- Música
/** Muestra y controla lo que suene EN LA TABLET (cualquier app de música). */
class MusicWidget(ctx: Context) : KiaWidget(ctx) {
    private val cover = ImageView(ctx).apply { scaleType = ImageView.ScaleType.CENTER_CROP }
    private val title = label(ctx, 22f, true)
    private val artist = label(ctx, 16f).apply { setTextColor(0xFFB0B8C0.toInt()) }
    private val prev = ctrl("⏮"); private val play = ctrl("▶"); private val next = ctrl("⏭")
    private var controller: MediaController? = null
    private val cn = ComponentName(ctx, MediaListener::class.java)
    private val msm = ctx.getSystemService(Context.MEDIA_SESSION_SERVICE) as MediaSessionManager

    private val sessionsListener = MediaSessionManager.OnActiveSessionsChangedListener { attach(it) }
    private val cb = object : MediaController.Callback() {
        override fun onMetadataChanged(metadata: MediaMetadata?) = refresh()
        override fun onPlaybackStateChanged(state: PlaybackState?) = refresh()
    }

    private fun ctrl(t: String) = TextView(context).apply {
        text = t; setTextColor(Color.WHITE); setTextSize(TypedValue.COMPLEX_UNIT_SP, 34f)
        gravity = Gravity.CENTER; setPadding(context.dp(18), context.dp(6), context.dp(18), context.dp(6))
    }

    init {
        val col = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER; setPadding(dp(12), dp(12), dp(12), dp(12)) }
        col.addView(cover, LinearLayout.LayoutParams(dp(120), dp(120)).apply { bottomMargin = dp(8) })
        col.addView(title); col.addView(artist)
        val row = LinearLayout(ctx).apply { gravity = Gravity.CENTER }
        row.addView(prev); row.addView(play); row.addView(next)
        col.addView(row)
        addView(col, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))

        prev.setOnClickListener { controller?.transportControls?.skipToPrevious() }
        next.setOnClickListener { controller?.transportControls?.skipToNext() }
        play.setOnClickListener {
            val c = controller ?: return@setOnClickListener
            if (c.playbackState?.state == PlaybackState.STATE_PLAYING) c.transportControls.pause() else c.transportControls.play()
        }
        title.setOnClickListener {
            if (controller == null) context.startActivity(
                Intent("android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }

    private fun dp(v: Int) = context.dp(v)

    override fun onStart() {
        try {
            msm.addOnActiveSessionsChangedListener(sessionsListener, cn)
            attach(msm.getActiveSessions(cn))
        } catch (e: SecurityException) {
            title.text = "Toca aquí y activa KiaPlay"
            artist.text = "en Acceso a notificaciones"
        }
    }

    override fun onStop() {
        try { msm.removeOnActiveSessionsChangedListener(sessionsListener) } catch (e: Exception) {}
        controller?.unregisterCallback(cb); controller = null
    }

    private fun attach(list: List<MediaController>?) {
        controller?.unregisterCallback(cb)
        controller = list?.firstOrNull()
        controller?.registerCallback(cb)
        refresh()
    }

    private fun refresh() {
        val c = controller
        if (c == null) { title.text = "Nada sonando"; artist.text = "Abre una app de música"; cover.setImageDrawable(null); play.text = "▶"; return }
        val m = c.metadata
        title.text = m?.getString(MediaMetadata.METADATA_KEY_TITLE) ?: "—"
        artist.text = m?.getString(MediaMetadata.METADATA_KEY_ARTIST) ?: ""
        cover.setImageBitmap(m?.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART))
        play.text = if (c.playbackState?.state == PlaybackState.STATE_PLAYING) "⏸" else "▶"
    }
}

// ---------------------------------------------------------------- Música (Android 4.4)
class MusicWidgetLite(ctx: Context) : KiaWidget(ctx) {
    init {
        val t = label(ctx, 20f).apply { text = "♪  Música\nSuena por el audio del carro" }
        addView(t, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
    }
}

// ---------------------------------------------------------------- Apps
class AppsWidget(ctx: Context) : KiaWidget(ctx) {
    init {
        val b = Button(ctx).apply {
            text = "Todas las apps"; setTextColor(Color.WHITE); setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f)
            setBackgroundColor(Color.TRANSPARENT)
            setOnClickListener { showDrawer() }
        }
        addView(b, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
    }

    private fun showDrawer() {
        val pm = context.packageManager
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val apps = pm.queryIntentActivities(intent, 0)
            .filter { it.activityInfo.packageName != context.packageName }
            .sortedBy { it.loadLabel(pm).toString().lowercase() }
        val grid = GridView(context).apply { numColumns = 4; verticalSpacing = context.dp(8); setPadding(context.dp(8), context.dp(8), context.dp(8), context.dp(8)) }
        grid.adapter = object : BaseAdapter() {
            override fun getCount() = apps.size
            override fun getItem(p: Int) = apps[p]
            override fun getItemId(p: Int) = p.toLong()
            override fun getView(p: Int, v: View?, parent: ViewGroup): View {
                val cell = (v as? LinearLayout) ?: LinearLayout(context).apply {
                    orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER
                    addView(ImageView(context), LinearLayout.LayoutParams(context.dp(48), context.dp(48)))
                    addView(TextView(context).apply { gravity = Gravity.CENTER; maxLines = 1; setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f) })
                }
                val ri = apps[p]
                (cell.getChildAt(0) as ImageView).setImageDrawable(ri.loadIcon(pm))
                (cell.getChildAt(1) as TextView).text = ri.loadLabel(pm)
                return cell
            }
        }
        val dlg = AlertDialog.Builder(context).setView(grid).create()
        grid.setOnItemClickListener { _, _, p, _ ->
            val a = apps[p].activityInfo
            context.startActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
                .setComponent(ComponentName(a.packageName, a.name)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            dlg.dismiss()
        }
        dlg.show()
    }
}
