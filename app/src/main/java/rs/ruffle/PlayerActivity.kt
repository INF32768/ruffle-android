package rs.ruffle

import android.annotation.SuppressLint
import android.content.Intent
import android.content.res.Configuration
import android.net.Uri
import android.os.Build
import android.os.Build.VERSION_CODES
import android.os.Bundle
import android.util.Log
import android.view.Menu
import android.view.MenuItem
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.widget.Button
import android.widget.EditText
import android.widget.PopupMenu
import android.widget.SeekBar
import androidx.appcompat.widget.SwitchCompat
import androidx.constraintlayout.widget.ConstraintLayout
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.core.widget.doAfterTextChanged
import com.google.androidgamesdk.GameActivity
import java.io.DataInputStream
import java.io.File
import java.io.IOException

class PlayerActivity : GameActivity() {
    @Suppress("unused")
    // Used by Rust
    private val swfBytes: ByteArray?
        get() {
            val uri = intent.data
            if (uri?.scheme == "content") {
                try {
                    contentResolver.openInputStream(uri).use { inputStream ->
                        if (inputStream == null) {
                            return null
                        }
                        val bytes = ByteArray(inputStream.available())
                        val dataInputStream = DataInputStream(inputStream)
                        dataInputStream.readFully(bytes)
                        return bytes
                    }
                } catch (ignored: IOException) {
                }
            }
            return null
        }

    @Suppress("unused")
    // Used by Rust
    private val swfUri: String?
        get() {
            return intent.dataString
        }

    @Suppress("unused")
    // Used by Rust
    private val traceOutput: String?
        get() {
            return intent.getStringExtra("traceOutput")
        }

    @Suppress("unused")
    // Used by Rust
    private fun navigateToUrl(url: String?) {
        startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
    }

    private var loc = IntArray(2)
    private var speedEnabled = false
    private var speedValue = SpeedControl.DEFAULT_SPEED
    private var speedPanel: View? = null
    private var speedPanelX: Float? = null
    private var speedPanelY: Float? = null
    private var speedPanelHost: ConstraintLayout? = null
    private var speedUiUpdating = false

    @Suppress("unused")
    // Handle of an EventLoopProxy over in rust-land
    private val eventLoopHandle: Long = 0

    @Suppress("unused")
    // Used by Rust
    private val locInWindow: IntArray
        get() {
            mSurfaceView.getLocationInWindow(loc)
            return loc
        }

    @Suppress("unused")
    // Used by Rust
    private val surfaceWidth: Int
        get() = mSurfaceView.width

    @Suppress("unused")
    // Used by Rust
    private val surfaceHeight: Int
        get() = mSurfaceView.height

    private external fun setSpeed(speed: Float)
    private external fun stepTick()
    private external fun keydown(keyTag: String)
    private external fun keyup(keyTag: String)
    private external fun requestContextMenu()
    private external fun runContextMenuCallback(index: Int)
    private external fun clearContextMenu()

    @Suppress("unused")
    // Used by Rust
    private fun showContextMenu(items: Array<String>) {
        runOnUiThread {
            val popup = PopupMenu(this, findViewById(R.id.button_cm))
            val menu = popup.menu
            if (Build.VERSION.SDK_INT >= VERSION_CODES.P) {
                menu.setGroupDividerEnabled(true)
            }
            var group = 1
            for (i in items.indices) {
                val elements = items[i].split(" ".toRegex(), limit = 4).toTypedArray()
                val enabled = elements[0].toBoolean()
                val separatorBefore = elements[1].toBoolean()
                val checked = elements[2].toBoolean()
                val caption = elements[3]
                if (separatorBefore) group += 1
                val item = menu.add(group, i, Menu.NONE, caption)
                item.setEnabled(enabled)
                if (checked) {
                    item.setCheckable(true)
                    item.setChecked(true)
                }
            }
            val exitItemId: Int = items.size
            val speedItemId: Int = items.size + 1
            menu.add(group, speedItemId, Menu.NONE, R.string.speed_menu_title)
            menu.add(group, exitItemId, Menu.NONE, "Exit")
            popup.setOnMenuItemClickListener { item: MenuItem ->
                when (item.itemId) {
                    exitItemId -> finish()
                    speedItemId -> showSpeedPanel()
                    else -> runContextMenuCallback(item.itemId)
                }
                true
            }
            popup.setOnDismissListener { clearContextMenu() }
            popup.show()
        }
    }

    private fun applySpeed() {
        val speed = SpeedControl.effectiveSpeed(speedEnabled, speedValue)
        setSpeed(speed.toFloat())
    }

    private fun showSpeedPanel() {
        speedPanel?.let {
            it.visibility = View.VISIBLE
            it.bringToFront()
            it.post { clampSpeedPanel() }
            return
        }
        val root = speedPanelHost ?: return
        val panel = layoutInflater.inflate(R.layout.dialog_speed, root, false)
        val speedSwitch = panel.findViewById<SwitchCompat>(R.id.speed_switch)
        val speedSlider = panel.findViewById<SeekBar>(R.id.speed_slider)
        val speedInput = panel.findViewById<EditText>(R.id.speed_input)
        val speedStep = panel.findViewById<View>(R.id.speed_step)
        val speedClose = panel.findViewById<View>(R.id.speed_close)
        val titleBar = panel.findViewById<View>(R.id.speed_title_bar)
        val title = panel.findViewById<View>(R.id.speed_title)

        // Only the numeric input may take focus. The other controls must not
        // steal hardware keyboard input from the game while the panel is open.
        speedSwitch.isFocusable = false
        speedSwitch.isFocusableInTouchMode = false
        speedSlider.isFocusable = false
        speedSlider.isFocusableInTouchMode = false
        speedStep.isFocusable = false
        speedStep.isFocusableInTouchMode = false
        speedClose.isFocusable = false
        speedClose.isFocusableInTouchMode = false

        speedSlider.max = SpeedControl.SLIDER_MAX_PROGRESS
        speedSwitch.isChecked = speedEnabled
        speedSlider.progress = SpeedControl.speedToProgress(speedValue)
        speedInput.setText(SpeedControl.formatSpeed(speedValue))
        speedSlider.isEnabled = speedEnabled
        speedInput.isEnabled = speedEnabled

        speedSwitch.setOnCheckedChangeListener { _, isChecked ->
            if (speedUiUpdating) {
                return@setOnCheckedChangeListener
            }
            speedEnabled = isChecked
            speedSlider.isEnabled = isChecked
            speedInput.isEnabled = isChecked
            applySpeed()
        }

        speedSlider.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                if (!fromUser || speedUiUpdating) {
                    return
                }
                val value = SpeedControl.progressToSpeed(progress)
                speedValue = value
                speedUiUpdating = true
                speedInput.setText(SpeedControl.formatSpeed(value))
                speedUiUpdating = false
                applySpeed()
            }

            override fun onStartTrackingTouch(seekBar: SeekBar?) {}
            override fun onStopTrackingTouch(seekBar: SeekBar?) {}
        })

        speedInput.doAfterTextChanged { text ->
            if (speedUiUpdating) {
                return@doAfterTextChanged
            }
            val value = SpeedControl.parseSpeedInput(text?.toString() ?: return@doAfterTextChanged)
                ?: return@doAfterTextChanged
            speedValue = value
            val progress = SpeedControl.speedToProgress(value)
            if (speedSlider.progress != progress) {
                speedUiUpdating = true
                speedSlider.progress = progress
                speedUiUpdating = false
            }
            applySpeed()
        }

        fun commitInput() {
            val value = SpeedControl.parseSpeedInput(speedInput.text?.toString() ?: "") ?: speedValue
            speedValue = value
            speedUiUpdating = true
            speedInput.setText(SpeedControl.formatSpeed(value))
            val progress = SpeedControl.speedToProgress(value)
            if (speedSlider.progress != progress) {
                speedSlider.progress = progress
            }
            speedUiUpdating = false
            applySpeed()
        }

        fun closePanel() {
            commitInput()
            val parent = panel.parent as? ViewGroup
            parent?.removeView(panel)
            if (speedPanel === panel) {
                speedPanel = null
            }
            if (!isFinishing && !isDestroyed) {
                mSurfaceView.requestFocus()
            }
        }

        speedInput.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_DONE) {
                commitInput()
                speedInput.clearFocus()
                mSurfaceView.requestFocus()
                true
            } else {
                false
            }
        }
        speedInput.setOnFocusChangeListener { _, hasFocus ->
            if (!hasFocus) {
                commitInput()
                if (!isFinishing && !isDestroyed) {
                    mSurfaceView.requestFocus()
                }
            }
        }

        speedStep.setOnClickListener { stepTick() }
        speedClose.setOnClickListener { closePanel() }
        val dragListener = createSpeedPanelDragListener(panel)
        titleBar.setOnTouchListener(dragListener)
        title.setOnTouchListener(dragListener)

        if (speedPanelX == null) {
            speedPanelX = dp(16f)
        }
        if (speedPanelY == null) {
            speedPanelY = dp(72f)
        }
        panel.translationX = speedPanelX!!
        panel.translationY = speedPanelY!!

        val params = panel.layoutParams as ConstraintLayout.LayoutParams
        params.startToStart = ConstraintLayout.LayoutParams.PARENT_ID
        params.topToTop = ConstraintLayout.LayoutParams.PARENT_ID
        root.addView(panel, params)
        speedPanel = panel
        panel.post { clampSpeedPanel() }
        mSurfaceView.requestFocus()
    }

    private fun createSpeedPanelDragListener(panel: View): View.OnTouchListener {
        return object : View.OnTouchListener {
            private var startRawX = 0f
            private var startRawY = 0f
            private var startX = 0f
            private var startY = 0f

            override fun onTouch(v: View, event: MotionEvent): Boolean {
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        startRawX = event.rawX
                        startRawY = event.rawY
                        startX = panel.translationX
                        startY = panel.translationY
                        return true
                    }
                    MotionEvent.ACTION_MOVE -> {
                        val parent = panel.parent as? View ?: return true
                        val maxX = (parent.width - panel.width).coerceAtLeast(0).toFloat()
                        val maxY = (parent.height - panel.height).coerceAtLeast(0).toFloat()
                        speedPanelX = (startX + event.rawX - startRawX).coerceIn(0f, maxX)
                        speedPanelY = (startY + event.rawY - startRawY).coerceIn(0f, maxY)
                        panel.translationX = speedPanelX!!
                        panel.translationY = speedPanelY!!
                        return true
                    }
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> return true
                }
                return false
            }
        }
    }

    private fun clampSpeedPanel() {
        val panel = speedPanel ?: return
        val parent = panel.parent as? View ?: return
        if (parent.width <= 0 || parent.height <= 0 || panel.width <= 0 || panel.height <= 0) {
            return
        }
        val maxX = (parent.width - panel.width).coerceAtLeast(0).toFloat()
        val maxY = (parent.height - panel.height).coerceAtLeast(0).toFloat()
        speedPanelX = (speedPanelX ?: 0f).coerceIn(0f, maxX)
        speedPanelY = (speedPanelY ?: 0f).coerceIn(0f, maxY)
        panel.translationX = speedPanelX!!
        panel.translationY = speedPanelY!!
    }

    private fun dp(value: Float): Float = value * resources.displayMetrics.density

    @Suppress("unused")
    // Used by Rust
    private fun getAndroidDataStorageDir(): String {
        // TODO It can also be placed in an external storage path in the future to share archived content
        val storageDirPath = "${filesDir.absolutePath}/ruffle/shared_objects"
        val storageDir = File(storageDirPath)
        if (!storageDir.exists()) {
            storageDir.mkdirs()
        }
        return storageDirPath
    }

    override fun onCreateSurfaceView() {
        val inflater = layoutInflater

        @SuppressLint("InflateParams")
        val layout = inflater.inflate(R.layout.keyboard, null) as ConstraintLayout
        speedPanelHost = layout

        contentViewId = View.generateViewId()
        layout.id = contentViewId
        setContentView(layout)
        mSurfaceView = InputEnabledSurfaceView(this)

        mSurfaceView.contentDescription = "Ruffle Player"

        val placeholder = findViewById<View>(R.id.placeholder)
        val pars = placeholder.layoutParams as ConstraintLayout.LayoutParams
        val parent = placeholder.parent as ViewGroup
        val index = parent.indexOfChild(placeholder)
        parent.removeView(placeholder)
        parent.addView(mSurfaceView, index)
        mSurfaceView.setLayoutParams(pars)
        // Overlay buttons must never take focus from the game surface. If one is
        // focused, it consumes hardware keys such as space and the arrow keys.
        val allButtons = gatherAllDescendantsOfType<Button>(layout, Button::class.java)
        for (b in allButtons) {
            b.isFocusable = false
            b.isFocusableInTouchMode = false
        }
        val keys = gatherAllDescendantsOfType<Button>(
            layout.getViewById(R.id.keyboard),
            Button::class.java
        )
        for (b in keys) {
            b.setOnTouchListener { view: View, motionEvent: MotionEvent ->
                val tag = view.tag as String
                if (motionEvent.action == MotionEvent.ACTION_DOWN) keydown(tag)
                if (motionEvent.action == MotionEvent.ACTION_UP) keyup(tag)
                view.performClick()
                false
            }
        }
        layout.findViewById<View>(R.id.button_kb).setOnClickListener {
            val keyboard = layout.getViewById(R.id.keyboard)
            if (keyboard.visibility == View.VISIBLE) {
                keyboard.visibility = View.GONE
            } else {
                keyboard.visibility = View.VISIBLE
            }
        }
        layout.findViewById<View>(R.id.button_cm)
            .setOnClickListener { requestContextMenu() }
        layout.requestLayout()
        layout.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> clampSpeedPanel() }
        mSurfaceView.isFocusable = true
        mSurfaceView.isFocusableInTouchMode = true
        mSurfaceView.requestFocus()
        // Mouse hover events are delivered through View.dispatchHoverEvent,
        // which GameActivity does not wire to its generic motion listener.
        mSurfaceView.setOnHoverListener { _, motionEvent ->
            processMotionEvent(motionEvent)
        }
        mSurfaceView.holder.addCallback(this)
        ViewCompat.setOnApplyWindowInsetsListener(mSurfaceView, this)
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        val keyboard = findViewById<View>(R.id.keyboard)
        val isLandscape = newConfig.orientation == Configuration.ORIENTATION_LANDSCAPE
        keyboard.visibility = if (isLandscape) View.GONE else View.VISIBLE
        speedPanel?.post { clampSpeedPanel() }
    }

    private fun hideSystemUI() {
        // This will put the game behind any cutouts and waterfalls on devices which have
        // them, so the corresponding insets will be non-zero.
        if (Build.VERSION.SDK_INT >= VERSION_CODES.R) {
            window.attributes.layoutInDisplayCutoutMode =
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
        }
        // From API 30 onwards, this is the recommended way to hide the system UI, rather than
        // using View.setSystemUiVisibility.
        val decorView = window.decorView
        val controller = WindowInsetsControllerCompat(
            window,
            decorView
        )
        controller.hide(WindowInsetsCompat.Type.systemBars())
        controller.hide(WindowInsetsCompat.Type.displayCutout())
        controller.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        nativeInit { message ->
            Log.e("ruffle", "Handling panic: $message")
            startActivity(
                Intent(this, PanicActivity::class.java).apply {
                    putExtra("message", message)
                }
            )
        }
        // When true, the app will fit inside any system UI windows.
        // When false, we render behind any system UI windows.
        WindowCompat.setDecorFitsSystemWindows(window, false)
        hideSystemUI()
        // You can set IME fields here or in native code using GameActivity_setImeEditorInfoFields.
        // We set the fields in native_engine.cpp.
        // super.setImeEditorInfoFields(InputType.TYPE_CLASS_TEXT,
        //     IME_ACTION_NONE, IME_FLAG_NO_FULLSCREEN );
        requestNoStatusBarFeature()
        supportActionBar?.hide()
        super.onCreate(savedInstanceState)
    }

    // Used by Rust
    @Suppress("unused")
    val isGooglePlayGames: Boolean
        get() {
            val pm = packageManager
            return pm.hasSystemFeature("com.google.android.play.feature.HPE_EXPERIENCE")
        }

    private fun requestNoStatusBarFeature() {
        // Hiding the status bar this way makes it see through when pulled down
        requestWindowFeature(Window.FEATURE_NO_TITLE)
        WindowInsetsControllerCompat(
            window,
            mSurfaceView
        ).hide(WindowInsetsCompat.Type.statusBars())
    }

    companion object {
        init {
            // load the native activity
            System.loadLibrary("ruffle_android")
        }

        @JvmStatic
        private external fun nativeInit(crashCallback: CrashCallback)

        private fun <T> gatherAllDescendantsOfType(v: View, t: Class<*>): List<T> {
            val result: MutableList<T> = ArrayList()
            @Suppress("UNCHECKED_CAST")
            if (t.isInstance(v)) result.add(v as T)
            if (v is ViewGroup) {
                for (i in 0 until v.childCount) {
                    result.addAll(gatherAllDescendantsOfType(v.getChildAt(i), t))
                }
            }
            return result
        }
    }

    fun interface CrashCallback {
        fun onCrash(message: String)
    }
}
