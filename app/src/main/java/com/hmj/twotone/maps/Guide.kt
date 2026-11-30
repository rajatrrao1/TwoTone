package com.hmj.twotone.maps

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.hmj.twotone.MainActivity
import com.hmj.twotone.R

/**
 * Following a route. The phone buzzes before each turn (twice for left, three times for
 * right), so it can stay in a pocket with the screen off. The notification and the guide
 * page show the next instruction.
 */
object Guide {
    var route by mutableStateOf<Route?>(null); private set
    var junctions by mutableStateOf<List<Junction>>(emptyList())
    var me by mutableStateOf<LatLng?>(null); private set
    /** Index in the route's line of where you are now. */
    var progress by mutableStateOf(0); private set
    var next by mutableStateOf<Step?>(null); private set
    var after by mutableStateOf<Step?>(null); private set
    /** Metres to [next], rounded so the screen only changes every so often. */
    var toNext by mutableStateOf(0); private set
    var left by mutableStateOf(0.0); private set
    var offRoute by mutableStateOf(false); private set
    var arrived by mutableStateOf(false); private set
    var rerouting by mutableStateOf(false); private set
    var noFix by mutableStateOf(true); private set

    val active: Boolean get() = route != null

    private val warned = mutableSetOf<Int>()
    private val told = mutableSetOf<Int>()
    private var offCount = 0

    private fun soon(m: TravelMode) = when (m) { TravelMode.CAR -> 500.0; TravelMode.WALK -> 70.0; else -> 150.0 }
    private fun now(m: TravelMode) = when (m) { TravelMode.CAR -> 140.0; TravelMode.WALK -> 20.0; else -> 40.0 }
    private fun offLimit(m: TravelMode) = when (m) { TravelMode.CAR -> 80.0; TravelMode.WALK -> 40.0; else -> 50.0 }

    fun start(ctx: Context, r: Route, js: List<Junction>) {
        set(r); junctions = js
        val i = Intent(ctx, GuideService::class.java).setAction(GuideService.START)
        if (Build.VERSION.SDK_INT >= 26) ctx.startForegroundService(i) else ctx.startService(i)
    }

    /** Forgets the route (the notification's stop button does this too). */
    fun clear() { route = null; junctions = emptyList(); next = null; after = null; arrived = false; offRoute = false }

    fun stop(ctx: Context) {
        clear()
        ctx.startService(Intent(ctx, GuideService::class.java).setAction(GuideService.STOP))
    }

    private fun set(r: Route) {
        route = r; progress = 0; warned.clear(); told.clear(); offCount = 0
        offRoute = false; arrived = false
        next = r.steps.getOrNull(1) ?: r.steps.firstOrNull(); after = r.steps.getOrNull(2)
        left = r.length
        toNext = 0
    }

    /** Plans again from where you are (bike, walk, car). */
    fun reroute(ctx: Context) {
        val r = route ?: return; val from = me ?: return
        if (r.mode == TravelMode.TRANSIT || rerouting) { offRoute = false; offCount = 0; return }
        rerouting = true
        Thread {
            val fresh = runCatching { Routing.plan(from, r.to, r.mode).first() }.getOrNull()
            val js = fresh?.let { f -> if (f.mode == TravelMode.WALK || f.mode == TravelMode.BIKE) runCatching { Routing.junctions(f) }.getOrDefault(emptyList()) else emptyList() }
            Handler(Looper.getMainLooper()).post {
                rerouting = false
                if (fresh != null && route != null) { set(fresh); junctions = js.orEmpty(); buzz(ctx, longArrayOf(0, 60)) }
            }
        }.start()
    }

    /** Called with every GPS fix while guiding. */
    fun update(ctx: Context, loc: Location) {
        val r = route ?: return
        val here = LatLng(loc.latitude, loc.longitude)
        me = here; noFix = false
        if (r.line.isEmpty()) return
        // Search a window ahead of where we were, so a road that doubles back doesn't confuse it.
        val from = (progress - 5).coerceAtLeast(0)
        val (idxNear, dNear) = Geo.nearest(r.line.subList(0, minOf(r.line.size, from + 600)), here, from)
        val (idx, d) = if (dNear > offLimit(r.mode)) Geo.nearest(r.line, here) else idxNear to dNear
        progress = idx

        if (d > offLimit(r.mode) && loc.accuracy < 60) {
            offCount++
            if (offCount == 3) { offRoute = true; buzz(ctx, longArrayOf(0, 600)) }
        } else { offCount = 0; offRoute = false }

        val endDist = Geo.metres(here, r.line.last())
        left = (r.length - r.along[idx]).coerceAtLeast(0.0)
        if (!arrived && (endDist < (if (r.mode == TravelMode.CAR) 50.0 else 25.0) || (left < 15 && d < 40))) {
            arrived = true; next = r.steps.lastOrNull(); after = null; toNext = 0
            buzz(ctx, longArrayOf(0, 120, 100, 120, 100, 120, 100, 120))
            GuideService.refresh(ctx)
            return
        }

        val ni = r.steps.indexOfFirst { it.index > idx }.let { if (it < 0) r.steps.size - 1 else it }
        val step = r.steps.getOrNull(ni)
        val dist = if (step == null) 0.0 else (r.along[step.index] - r.along[idx]).coerceAtLeast(0.0)
        val changed = step != next
        next = step; after = r.steps.getOrNull(ni + 1)
        val rounded = when { dist < 100 -> (dist / 10).toInt() * 10; dist < 1000 -> (dist / 50).toInt() * 50; else -> (dist / 500).toInt() * 500 }
        if (changed || rounded != toNext) { toNext = rounded; GuideService.refresh(ctx) }

        if (step != null && step.text != "arrive") {
            if (dist < soon(r.mode) && dist > now(r.mode) && warned.add(ni)) buzz(ctx, longArrayOf(0, 40))
            if (dist <= now(r.mode) && told.add(ni)) buzz(ctx, when (step.side) {
                "L" -> longArrayOf(0, 180, 150, 180)
                "R" -> longArrayOf(0, 180, 150, 180, 150, 180)
                else -> longArrayOf(0, 350)
            })
        }
    }

    /** The next knooppunt ahead, if the route has them. */
    fun nextJunction(): Pair<Junction, Double>? {
        val r = route ?: return null
        val here = r.along.getOrNull(progress) ?: return null
        val j = junctions.firstOrNull { it.along > here + 5 } ?: return null
        return j to (j.along - here)
    }

    fun buzz(ctx: Context, pattern: LongArray) {
        @Suppress("DEPRECATION")
        val v = ctx.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator ?: return
        try { v.vibrate(VibrationEffect.createWaveform(pattern, -1)) } catch (e: Exception) { }
    }

    fun headline(): String = when {
        arrived -> "you have arrived"
        offRoute -> "off the route"
        else -> next?.text ?: "follow the route"
    }

    fun subline(): String {
        if (arrived) return ""
        val parts = mutableListOf<String>()
        if (next != null) parts += "in " + Geo.distance(toNext.toDouble())
        parts += Geo.distance(left) + " to go"
        return parts.joinToString(" · ")
    }
}

/** Keeps GPS running while guiding, also with the screen off. */
class GuideService : Service(), LocationListener {
    companion object {
        const val START = "start"
        const val STOP = "stop"
        private const val CHANNEL = "guide"
        private const val ID = 7301
        private var instance: GuideService? = null
        fun refresh(ctx: Context) { instance?.post() }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        instance = this
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL, "Directions", NotificationManager.IMPORTANCE_DEFAULT).apply {
                setShowBadge(false); setSound(null, null); enableVibration(false)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            }
        )
    }

    @SuppressLint("MissingPermission")
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == STOP || Guide.route == null) {
            Guide.clear(); finish(); return START_NOT_STICKY
        }
        val n = build()
        try {
            if (Build.VERSION.SDK_INT >= 29) startForeground(ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION)
            else startForeground(ID, n)
        } catch (e: Exception) {
            getSystemService(NotificationManager::class.java).notify(ID, n)
        }
        val lm = getSystemService(Context.LOCATION_SERVICE) as LocationManager
        try {
            lm.removeUpdates(this)
            lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1500L, 2f, this, Looper.getMainLooper())
        } catch (e: Exception) { }
        return START_NOT_STICKY
    }

    private fun finish() {
        try { (getSystemService(Context.LOCATION_SERVICE) as LocationManager).removeUpdates(this) } catch (e: Exception) { }
        try { stopForeground(STOP_FOREGROUND_REMOVE) } catch (e: Exception) { }
        stopSelf()
    }

    override fun onDestroy() {
        try { (getSystemService(Context.LOCATION_SERVICE) as LocationManager).removeUpdates(this) } catch (e: Exception) { }
        instance = null
        super.onDestroy()
    }

    override fun onLocationChanged(location: Location) { Guide.update(this, location) }
    @Deprecated("Deprecated in Java") override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}
    override fun onProviderEnabled(provider: String) {}
    override fun onProviderDisabled(provider: String) {}

    private fun build(): Notification {
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java).putExtra("openGuide", true)
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val stop = PendingIntent.getService(
            this, 1, Intent(this, GuideService::class.java).setAction(STOP), PendingIntent.FLAG_IMMUTABLE
        )
        return Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_map)
            .setContentTitle(Guide.headline())
            .setContentText(Guide.subline())
            .setContentIntent(open)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setCategory(Notification.CATEGORY_NAVIGATION)
            .addAction(Notification.Action.Builder(null, "stop", stop).build())
            .build()
    }

    fun post() {
        if (Guide.route == null) return
        try { getSystemService(NotificationManager::class.java).notify(ID, build()) } catch (e: Exception) { }
    }
}
