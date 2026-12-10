package com.custom.luaautoclicker

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.view.*
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import androidx.core.app.NotificationCompat
import org.luaj.vm2.LuaValue
import org.luaj.vm2.Varargs
import org.luaj.vm2.lib.OneArgFunction
import org.luaj.vm2.lib.TwoArgFunction
import org.luaj.vm2.lib.VarArgFunction
import org.luaj.vm2.lib.ZeroArgFunction
import org.luaj.vm2.lib.jse.JsePlatform

class FloatingService : Service() {

    private lateinit var windowManager: WindowManager
    private lateinit var floatingView: View
    private lateinit var tvLuaConsole: TextView
    private var scriptThread: Thread? = null
    @Volatile private var isRunning = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        startForegroundNotification()
        setupFloatingWindow()
    }

    private fun startForegroundNotification() {
        val channelId = "lua_overlay_channel"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(channelId, "Lua Mod Menu", NotificationManager.IMPORTANCE_LOW)
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
        val notification = NotificationCompat.Builder(this, channelId)
            .setContentTitle("Lua Mod Menu Aktif")
            .setContentText("Floating menu berjalan di latar belakang")
            .setSmallIcon(android.R.drawable.ic_media_play)
            .build()
        startForeground(1, notification)
    }

    private fun setupFloatingWindow() {
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        floatingView = LayoutInflater.from(this).inflate(R.layout.layout_floating_menu, null)

        val layoutFlag = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            WindowManager.LayoutParams.TYPE_PHONE
        }

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            layoutFlag,
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = 100
            y = 200
        }

        val btnToggle = floatingView.findViewById<Button>(R.id.btnToggleIcon)
        val panelEditor = floatingView.findViewById<LinearLayout>(R.id.panelEditor)
        val tabCheats = floatingView.findViewById<Button>(R.id.tabCheats)
        val tabLua = floatingView.findViewById<Button>(R.id.tabLua)
        val viewTabCheats = floatingView.findViewById<LinearLayout>(R.id.viewTabCheats)
        val viewTabLua = floatingView.findViewById<LinearLayout>(R.id.viewTabLua)
        val etLuaScript = floatingView.findViewById<EditText>(R.id.etLuaScript)
        tvLuaConsole = floatingView.findViewById(R.id.tvLuaConsole)
        val btnRun = floatingView.findViewById<Button>(R.id.btnRunLua)
        val btnStop = floatingView.findViewById<Button>(R.id.btnStopLua)
        val btnClear = floatingView.findViewById<Button>(R.id.btnClearLua)
        val btnMinimize = floatingView.findViewById<Button>(R.id.btnMinimize)
        val swAutoTap = floatingView.findViewById<Switch>(R.id.swAutoTap)
        val swAntiAfk = floatingView.findViewById<Switch>(R.id.swAntiAfk)

        etLuaScript.setText(
            """
            print("Mulai script...")
            while isRunning() do
                tap(500, 1200)
                sleep(800)
            end
            """.trimIndent()
        )

        tabCheats.setOnClickListener {
            viewTabCheats.visibility = View.VISIBLE
            viewTabLua.visibility = View.GONE
            tabCheats.setTextColor(Color.parseColor("#4CAF50"))
            tabLua.setTextColor(Color.WHITE)
        }

        tabLua.setOnClickListener {
            viewTabCheats.visibility = View.GONE
            viewTabLua.visibility = View.VISIBLE
            tabLua.setTextColor(Color.parseColor("#4CAF50"))
            tabCheats.setTextColor(Color.WHITE)
        }

        swAutoTap.setOnCheckedChangeListener { _, isChecked ->
            if (isChecked) {
                swAntiAfk.isChecked = false
                executeLuaScript("while isRunning() do tap(540, 1200); sleep(150) end")
            } else {
                stopLuaScript()
            }
        }

        swAntiAfk.setOnCheckedChangeListener { _, isChecked ->
            if (isChecked) {
                swAutoTap.isChecked = false
                executeLuaScript("while isRunning() do swipe(400, 1000, 700, 1000, 300); sleep(30000) end")
            } else {
                stopLuaScript()
            }
        }

        btnToggle.setOnTouchListener(object : View.OnTouchListener {
            private var initialX = 0
            private var initialY = 0
            private var initialTouchX = 0f
            private var initialTouchY = 0f

            override fun onTouch(v: View, event: MotionEvent): Boolean {
                when (event.action) {
                    MotionEvent.ACTION_DOWN -> {
                        initialX = params.x
                        initialY = params.y
                        initialTouchX = event.rawX
                        initialTouchY = event.rawY
                        return true
                    }
                    MotionEvent.ACTION_MOVE -> {
                        params.x = initialX + (event.rawX - initialTouchX).toInt()
                        params.y = initialY + (event.rawY - initialTouchY).toInt()
                        windowManager.updateViewLayout(floatingView, params)
                        return true
                    }
                    MotionEvent.ACTION_UP -> {
                        if (Math.abs(event.rawX - initialTouchX) < 10 && Math.abs(event.rawY - initialTouchY) < 10) {
                            btnToggle.visibility = View.GONE
                            panelEditor.visibility = View.VISIBLE
                        }
                        return true
                    }
                }
                return false
            }
        })

        btnMinimize.setOnClickListener {
            panelEditor.visibility = View.GONE
            btnToggle.visibility = View.VISIBLE
        }

        btnRun.setOnClickListener {
            executeLuaScript(etLuaScript.text.toString())
        }

        btnStop.setOnClickListener {
            stopLuaScript()
        }

        btnClear.setOnClickListener {
            etLuaScript.setText("")
            tvLuaConsole.text = "[Console Dibersihkan]"
        }

        windowManager.addView(floatingView, params)
    }

    private fun appendConsole(msg: String) {
        Handler(Looper.getMainLooper()).post {
            tvLuaConsole.append("\n> $msg")
        }
    }

    private fun executeLuaScript(script: String) {
        if (AutoClickAccessibilityService.instance == null) {
            Toast.makeText(this, "Aktifkan Layanan Aksesibilitas dulu!", Toast.LENGTH_SHORT).show()
            return
        }
        stopLuaScript()
        isRunning = true
        Toast.makeText(this, "Script Lua Dijalankan", Toast.LENGTH_SHORT).show()

        scriptThread = Thread {
            try {
                val globals = JsePlatform.standardGlobals()

                globals.set("tap", object : TwoArgFunction() {
                    override fun call(x: LuaValue, y: LuaValue): LuaValue {
                        AutoClickAccessibilityService.instance?.performTap(x.tofloat(), y.tofloat())
                        return LuaValue.NIL
                    }
                })

                globals.set("swipe", object : VarArgFunction() {
                    override fun invoke(args: Varargs): Varargs {
                        val x1 = args.arg(1).tofloat()
                        val y1 = args.arg(2).tofloat()
                        val x2 = args.arg(3).tofloat()
                        val y2 = args.arg(4).tofloat()
                        val dur = if (args.narg() >= 5) args.arg(5).tolong() else 300L
                        AutoClickAccessibilityService.instance?.performSwipe(x1, y1, x2, y2, dur)
                        return LuaValue.NIL
                    }
                })

                globals.set("sleep", object : OneArgFunction() {
                    override fun call(ms: LuaValue): LuaValue {
                        if (isRunning) Thread.sleep(ms.tolong())
                        return LuaValue.NIL
                    }
                })

                globals.set("isRunning", object : ZeroArgFunction() {
                    override fun call(): LuaValue = LuaValue.valueOf(isRunning)
                })

                globals.set("print", object : VarArgFunction() {
                    override fun invoke(args: Varargs): Varargs {
                        val msg = (1..args.narg()).joinToString("\t") { args.arg(it).tojstring() }
                        appendConsole(msg)
                        return LuaValue.NIL
                    }
                })

                globals.load(script).call()
            } catch (e: InterruptedException) {
                // Dihentikan manual
            } catch (e: Exception) {
                appendConsole("Error: ${e.message}")
            } finally {
                isRunning = false
            }
        }
        scriptThread?.start()
    }

    private fun stopLuaScript() {
        isRunning = false
        scriptThread?.interrupt()
        scriptThread = null
        Toast.makeText(this, "Script Dihentikan", Toast.LENGTH_SHORT).show()
    }

    override fun onDestroy() {
        super.onDestroy()
        stopLuaScript()
        if (::floatingView.isInitialized) windowManager.removeView(floatingView)
    }
}
