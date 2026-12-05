package app.snapmind.overlay

import android.annotation.SuppressLint
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.core.app.NotificationCompat
import app.snapmind.R
import app.snapmind.app
import app.snapmind.data.CollectionMember
import app.snapmind.data.ShotCollection
import app.snapmind.processing.Images
import app.snapmind.processing.Notifications
import app.snapmind.ui.MainActivity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs

/**
 * Optional overlay: a draggable thumbnail with circular drop zones for collections. It runs only
 * while the bubble is on screen and closes itself after a minute.
 */
class BubbleService : Service() {
    private val windows by lazy { getSystemService(WindowManager::class.java) }
    private val handler = Handler(Looper.getMainLooper())
    private var bubble: View? = null
    private var zones: LinearLayout? = null
    private var job: Job? = null
    private val timeout = Runnable { stopSelf() }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val note = NotificationCompat.Builder(this, Notifications.BUBBLE)
            .setSmallIcon(R.drawable.ic_stat).setContentTitle("Screenshot bubble is open").build()
        if (Build.VERSION.SDK_INT >= 34) startForeground(7, note, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE) else startForeground(7, note)
        val shotId = intent?.getLongExtra(MainActivity.EXTRA_SHOT, -1L) ?: -1L
        if (shotId < 0 || !Settings.canDrawOverlays(this)) {
            stopSelf()
            return START_NOT_STICKY
        }
        getSystemService(android.app.NotificationManager::class.java).cancel("shot", shotId.toInt())
        removeViews()
        job?.cancel()
        job = app.scope.launch {
            val shot = app.repository.shots.get(shotId) ?: return@launch stopSelf()
            val thumb = withContext(Dispatchers.IO) { Images.decode(this@BubbleService, Uri.parse(shot.uri), 360) }
            val collections = app.repository.organize.collections().take(5)
            show(shotId, ImageView(this@BubbleService).apply { setImageBitmap(thumb); scaleType = ImageView.ScaleType.CENTER_CROP }, collections)
        }
        handler.removeCallbacks(timeout)
        handler.postDelayed(timeout, 60_000)
        return START_NOT_STICKY
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun params(w: Int, h: Int) = WindowManager.LayoutParams(
        w, h, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
        PixelFormat.TRANSLUCENT,
    )

    private fun circle(label: String, color: Int) = TextView(this).apply {
        text = label
        textSize = 12f
        maxLines = 2
        gravity = Gravity.CENTER
        setTextColor(Color.WHITE)
        background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(color); setStroke(dp(2), Color.WHITE) }
        layoutParams = LinearLayout.LayoutParams(dp(60), dp(60)).apply { setMargins(dp(3), 0, dp(3), 0) }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun show(shotId: Long, image: ImageView, collections: List<ShotCollection>) {
        val frame = FrameLayout(this).apply {
            setPadding(dp(3), dp(3), dp(3), dp(3))
            background = GradientDrawable().apply { cornerRadius = dp(14).toFloat(); setColor(Color.WHITE) }
            addView(image)
            contentDescription = "Screenshot bubble. Drag onto a folder, or tap to open."
        }
        val position = params(dp(72), dp(110)).apply { gravity = Gravity.TOP or Gravity.START; x = dp(12); y = dp(160) }
        val row = LinearLayout(this).apply { gravity = Gravity.CENTER; visibility = View.INVISIBLE }
        val targets = collections.map { c -> circle("${c.emoji}\n${c.name.take(8)}", c.color.toInt()) to c } + (circle("✕\nClose", Color.DKGRAY) to null)
        targets.forEach { row.addView(it.first) }
        windows.addView(row, params(WindowManager.LayoutParams.MATCH_PARENT, dp(80)).apply { gravity = Gravity.BOTTOM; y = dp(72) })
        zones = row

        var startX = 0f
        var startY = 0f
        var originX = 0
        var originY = 0
        var dragging = false
        val slop = ViewConfiguration.get(this).scaledTouchSlop
        fun target(x: Float, y: Float) = targets.firstOrNull { (view, _) ->
            val at = IntArray(2)
            view.getLocationOnScreen(at)
            Rect(at[0], at[1] - dp(12), at[0] + view.width, at[1] + view.height + dp(12)).contains(x.toInt(), y.toInt())
        }
        frame.setOnTouchListener { _, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> { startX = e.rawX; startY = e.rawY; originX = position.x; originY = position.y; dragging = false }
                MotionEvent.ACTION_MOVE -> {
                    if (abs(e.rawX - startX) > slop || abs(e.rawY - startY) > slop) dragging = true
                    if (dragging) {
                        row.visibility = View.VISIBLE
                        position.x = originX + (e.rawX - startX).toInt()
                        position.y = originY + (e.rawY - startY).toInt()
                        windows.updateViewLayout(frame, position)
                        val over = target(e.rawX, e.rawY)?.first
                        targets.forEach { it.first.scaleX = if (it.first == over) 1.2f else 1f; it.first.scaleY = it.first.scaleX }
                    }
                }
                MotionEvent.ACTION_UP -> {
                    row.visibility = View.INVISIBLE
                    if (!dragging) {
                        startActivity(Intent(this, MainActivity::class.java).setAction(MainActivity.ACTION_OPEN).putExtra(MainActivity.EXTRA_SHOT, shotId).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                        stopSelf()
                    } else {
                        val hit = target(e.rawX, e.rawY)
                        if (hit != null) {
                            val collection = hit.second
                            if (collection != null) app.scope.launch {
                                app.repository.organize.addMember(CollectionMember(collection.id, shotId))
                                Toast.makeText(app, "Added to ${collection.name}", Toast.LENGTH_SHORT).show()
                            }
                            stopSelf()
                        }
                    }
                }
                MotionEvent.ACTION_CANCEL -> row.visibility = View.INVISIBLE
            }
            true
        }
        windows.addView(frame, position)
        bubble = frame
    }

    private fun removeViews() {
        listOfNotNull(bubble, zones).forEach { if (it.isAttachedToWindow) windows.removeView(it) }
        bubble = null
        zones = null
    }

    override fun onDestroy() {
        job?.cancel()
        handler.removeCallbacks(timeout)
        removeViews()
        super.onDestroy()
    }
}
