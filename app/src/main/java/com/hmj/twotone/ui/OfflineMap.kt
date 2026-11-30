package com.hmj.twotone.ui

import android.annotation.SuppressLint
import android.app.Application
import android.view.GestureDetector
import android.view.MotionEvent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import com.hmj.twotone.maps.Junction
import com.hmj.twotone.maps.LatLng
import org.mapsforge.core.graphics.Paint
import org.mapsforge.core.graphics.Style
import org.mapsforge.core.model.LatLong
import org.mapsforge.map.android.graphics.AndroidGraphicFactory
import org.mapsforge.map.android.util.AndroidUtil
import org.mapsforge.map.android.view.MapView
import org.mapsforge.map.layer.overlay.FixedPixelCircle
import org.mapsforge.map.layer.overlay.Polyline
import org.mapsforge.map.layer.renderer.TileRendererLayer
import org.mapsforge.map.reader.MapFile
import org.mapsforge.map.rendertheme.StreamRenderTheme
import java.io.File
import kotlin.math.PI
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.tan

/** Lets the buttons under the map zoom and move it. */
class MapHandle {
    var view: MapView? = null
    internal var routeOuter: Polyline? = null
    internal var routeInner: Polyline? = null
    internal var meDot: FixedPixelCircle? = null
    internal var meCore: FixedPixelCircle? = null
    internal var target: FixedPixelCircle? = null
    internal var shownRoute: List<LatLng>? = null
    /** Whether the map has moved to you yet (done once, when the first position comes in). */
    internal var foundMe = false
    internal var lastMe: LatLng? = null

    fun zoom(by: Int) {
        val v = view ?: return
        val z = (v.model.mapViewPosition.zoomLevel + by).coerceIn(7, 20)
        v.setZoomLevel(z.toByte())
    }

    fun centre(at: LatLng) { view?.setCenter(LatLong(at.lat, at.lon)) }

    /** Centre on [at] and zoom in to street level (or stay closer if already closer). */
    fun focusOn(at: LatLng, zoom: Int = 17) {
        val v = view ?: return
        v.setCenter(LatLong(at.lat, at.lon))
        if (v.model.mapViewPosition.zoomLevel < zoom) v.setZoomLevel(zoom.toByte())
    }
}

private fun paint(color: Int, width: Float, style: Style): Paint =
    AndroidGraphicFactory.INSTANCE.createPaint().apply {
        setColor(color); setStrokeWidth(width); setStyle(style)
    }

private const val BLACK = 0xFF000000.toInt()
private const val WHITE = 0xFFFFFFFF.toInt()

/** Zoom that fits a span of [deg] degrees (longitude) or mercator [merc] into [px] pixels. */
private fun fitZoom(px: Int, tile: Int, lonSpan: Double, latA: Double, latB: Double): Int {
    fun y(lat: Double) = ln(tan(PI / 4 + Math.toRadians(lat) / 2))
    val zLon = if (lonSpan <= 0) 18.0 else ln(px * 0.8 * 360.0 / (lonSpan * tile)) / ln(2.0)
    val ySpan = kotlin.math.abs(y(latA) - y(latB))
    val zLat = if (ySpan <= 0) 18.0 else ln(px * 0.8 * 2 * PI / (ySpan * tile)) / ln(2.0)
    return floor(minOf(zLon, zLat)).toInt().coerceIn(8, 18)
}

/**
 * The offline map, drawn by mapsforge with Two Tone's black-and-white style.
 * Tap anywhere to ask what's there.
 */
@SuppressLint("ClickableViewAccessibility")
@Composable
fun OfflineMap(
    openMap: () -> MapFile,
    focus: LatLng?,
    route: List<LatLng>,
    target: LatLng?,
    me: LatLng?,
    junctions: List<Junction>,
    handle: MapHandle,
    onTap: (LatLng) -> Unit,
    modifier: Modifier = Modifier
) {
    val tap by rememberUpdatedState(onTap)
    AndroidView(
        modifier = modifier,
        factory = { c ->
          try {
            AndroidGraphicFactory.createInstance(c.applicationContext as Application)
            val mv = MapView(c)
            mv.isClickable = true
            mv.mapScaleBar.setVisible(true)
            mv.setBuiltInZoomControls(false)
            mv.setZoomLevelMin(7.toByte())
            mv.setZoomLevelMax(20.toByte())
            val cache = AndroidUtil.createTileCache(
                c, "twotone-map", mv.model.displayModel.tileSize, 1f, mv.model.frameBufferModel.overdrawFactor
            )
            val layer = TileRendererLayer(cache, openMap(), mv.model.mapViewPosition, AndroidGraphicFactory.INSTANCE)
            layer.setXmlRenderTheme(StreamRenderTheme("", c.assets.open("twotone-map.xml")))
            mv.layerManager.layers.add(layer)

            // The route: a thick ink line with a paper line inside, so it stands apart from roads.
            val outer = Polyline(paint(BLACK, 14f, Style.STROKE), AndroidGraphicFactory.INSTANCE)
            val inner = Polyline(paint(WHITE, 5f, Style.STROKE), AndroidGraphicFactory.INSTANCE)
            val pts = route.map { LatLong(it.lat, it.lon) }
            outer.latLongs.addAll(pts); inner.latLongs.addAll(pts)
            mv.layerManager.layers.add(outer); mv.layerManager.layers.add(inner)
            handle.routeOuter = outer; handle.routeInner = inner; handle.shownRoute = route

            junctions.forEach { j ->
                mv.layerManager.layers.add(
                    FixedPixelCircle(LatLong(j.at.lat, j.at.lon), 9f, paint(WHITE, 0f, Style.FILL), paint(BLACK, 4f, Style.STROKE))
                )
            }
            target?.let {
                val t = FixedPixelCircle(LatLong(it.lat, it.lon), 13f, paint(BLACK, 0f, Style.FILL), paint(WHITE, 3f, Style.STROKE))
                mv.layerManager.layers.add(t); handle.target = t
            }
            val start = me ?: focus ?: target ?: route.firstOrNull() ?: LatLng(52.09, 5.12)
            // You: a ring with a dot in the middle. The place you're going: a solid disc.
            val dot = FixedPixelCircle(LatLong(start.lat, start.lon), 16f, paint(WHITE, 0f, Style.FILL), paint(BLACK, 5f, Style.STROKE))
            val core = FixedPixelCircle(LatLong(start.lat, start.lon), 6f, paint(BLACK, 0f, Style.FILL), null)
            if (me != null) { mv.layerManager.layers.add(dot); mv.layerManager.layers.add(core) }
            handle.meDot = dot; handle.meCore = core

            // Where to look first: the chosen point, else the whole route, else you.
            val centre = focus ?: if (route.size > 1) null else (me ?: target ?: start)
            handle.foundMe = me != null || focus != null || route.size > 1
            if (centre != null) {
                mv.setCenter(LatLong(centre.lat, centre.lon)); mv.setZoomLevel((if (focus != null) 17 else 16).toByte())
            } else {
                val minLat = route.minOf { it.lat }; val maxLat = route.maxOf { it.lat }
                val minLon = route.minOf { it.lon }; val maxLon = route.maxOf { it.lon }
                mv.setCenter(LatLong((minLat + maxLat) / 2, (minLon + maxLon) / 2)); mv.setZoomLevel(13.toByte())
                mv.post {
                    val px = minOf(mv.width, mv.height).takeIf { it > 0 } ?: return@post
                    mv.setZoomLevel(fitZoom(px, mv.model.displayModel.tileSize, maxLon - minLon, minLat, maxLat).toByte())
                }
            }

            val gestures = GestureDetector(c, object : GestureDetector.SimpleOnGestureListener() {
                override fun onSingleTapConfirmed(e: MotionEvent): Boolean {
                    val ll = mv.mapViewProjection.fromPixels(e.x.toDouble(), e.y.toDouble()) ?: return false
                    tap(LatLng(ll.latitude, ll.longitude))
                    return true
                }
            })
            mv.setOnTouchListener { _, ev -> gestures.onTouchEvent(ev); false }
            handle.view = mv
            mv
          } catch (e: Throwable) {
            // Show what went wrong in place of the map, rather than closing Two Tone.
            com.hmj.twotone.CrashLog.record(c, "map", e)
            handle.view = null
            android.widget.TextView(c).apply {
                text = "The map couldn't be opened.\n\n${e.javaClass.simpleName}: ${e.message ?: ""}"
                setTextColor(BLACK); setBackgroundColor(WHITE); textSize = 16f; setPadding(40, 40, 40, 40)
            }
          }
        },
        update = update@{ v ->
            val mv = v as? MapView ?: return@update
            // Follow your position, and a new route after planning again. The map is only redrawn
            // when you have moved, because every redraw makes the E-ink screen refresh.
            val dot = handle.meDot; val core = handle.meCore
            if (me != null && dot != null && core != null && me != handle.lastMe) {
                handle.lastMe = me
                if (!mv.layerManager.layers.contains(dot)) { mv.layerManager.layers.add(dot); mv.layerManager.layers.add(core) }
                dot.setLatLong(LatLong(me.lat, me.lon)); core.setLatLong(LatLong(me.lat, me.lon))
                dot.requestRedraw(); core.requestRedraw()
                // Opened before the phone knew where it was: go there once it does.
                if (!handle.foundMe) { handle.foundMe = true; handle.focusOn(me, 16) }
            }
            if (handle.shownRoute !== route) {
                val pts = route.map { LatLong(it.lat, it.lon) }
                handle.routeOuter?.let { it.latLongs.clear(); it.latLongs.addAll(pts); it.requestRedraw() }
                handle.routeInner?.let { it.latLongs.clear(); it.latLongs.addAll(pts); it.requestRedraw() }
                handle.shownRoute = route
            }
        }
    )
    DisposableEffect(Unit) {
        onDispose {
            handle.view?.destroyAll()
            handle.view = null
            AndroidGraphicFactory.clearResourceMemoryCache()
        }
    }
}
