package `in`.lkev.irsender

import android.animation.ValueAnimator
import android.content.Intent
import android.content.res.ColorStateList
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.WindowManager
import androidx.activity.OnBackPressedCallback
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.core.view.updatePadding
import com.google.android.material.bottomnavigation.BottomNavigationView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.snackbar.Snackbar
import `in`.lkev.pixmob.Command
import `in`.lkev.pixmob.Rgb

class MainActivity : AppCompatActivity(), ShowController.Ui {
    private enum class Page { SHOW, SONGS, MANUAL, SETTINGS }

    private lateinit var controller: ShowController
    private lateinit var showPage: ShowPage
    private lateinit var songsPage: SongsPage
    private lateinit var manualPage: ManualPage
    private lateinit var settingsPage: SettingsPage
    private lateinit var nav: BottomNavigationView
    private lateinit var pages: Map<Page, View>
    private var page = Page.SHOW
    private var beforeSettings = Page.SHOW
    private var ramp = Ramp.UNLIT
    private var rampAnimator: ValueAnimator? = null
    private val ui = Handler(Looper.getMainLooper())
    private val tick = object : Runnable {
        override fun run() {
            when (page) {
                Page.SHOW -> showPage.tick()
                Page.SONGS -> songsPage.tick()
                else -> {}
            }
            ui.postDelayed(this, TICK_MS)
        }
    }
    private val back = object : OnBackPressedCallback(false) {
        override fun handleOnBackPressed() = if (page == Page.SETTINGS) open(beforeSettings) else open(Page.SHOW)
    }
    private val importFile = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let(::importShow) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContentView(R.layout.activity_main)

        controller = ShowController(this, this)
        val openSettings = { openSettings() }
        showPage = ShowPage(findViewById(R.id.pageShow), controller, { open(Page.SONGS) }, ::pickShow, openSettings)
        songsPage = SongsPage(findViewById(R.id.pageSongs), controller, openSettings) { open(Page.SHOW) }
        manualPage = ManualPage(findViewById(R.id.pageManual), controller, openSettings, ::onMessage)
        settingsPage = SettingsPage(findViewById(R.id.pageSettings), controller, { open(beforeSettings) }, ::pickImport, ::pickShare)
        nav = findViewById(R.id.nav)
        pages = mapOf(
            Page.SHOW to findViewById(R.id.pageShow),
            Page.SONGS to findViewById(R.id.pageSongs),
            Page.MANUAL to findViewById(R.id.pageManual),
            Page.SETTINGS to findViewById(R.id.pageSettings),
        )

        val toolbars = listOf(showPage.toolbar, songsPage.toolbar, manualPage.toolbar, settingsPage.toolbar)
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.main)) { _, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            toolbars.forEach { it.updatePadding(top = bars.top, left = bars.left, right = bars.right) }
            insets
        }
        nav.setOnItemSelectedListener { item ->
            show(
                when (item.itemId) {
                    R.id.navSongs -> Page.SONGS
                    R.id.navManual -> Page.MANUAL
                    else -> Page.SHOW
                },
            )
            true
        }
        onBackPressedDispatcher.addCallback(this, back)
        showPage.field.onStableColor = ::onLight

        controller.start()
        applyRamp(ramp)
        show(Page.SHOW)
        onShowChanged()
    }

    override fun onResume() {
        super.onResume()
        controller.resume()
        ui.post(tick)
    }

    override fun onPause() {
        ui.removeCallbacks(tick)
        super.onPause()
    }

    override fun onDestroy() {
        rampAnimator?.cancel()
        controller.destroy()
        super.onDestroy()
    }

    override fun onShowChanged() {
        showPage.update()
        songsPage.update()
        manualPage.update()
        settingsPage.update()
        if (controller.keepsScreenOn) {
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    override fun onLog(message: String) = manualPage.log(message)

    override fun onSent(commands: List<Command>) = showPage.field.receive(commands)

    override fun onMessage(text: String) {
        Snackbar.make(findViewById(R.id.coordinator), text, Snackbar.LENGTH_LONG).show()
    }

    /** Navigates as a tap on the bar would; Settings sits outside it. */
    private fun open(target: Page) {
        val item = when (target) {
            Page.SHOW -> R.id.navShow
            Page.SONGS -> R.id.navSongs
            Page.MANUAL -> R.id.navManual
            Page.SETTINGS -> null
        }
        // the bar's listener shows the page; selecting from inside it would call it again
        if (item != null && nav.selectedItemId != item) nav.selectedItemId = item else show(target)
    }

    private fun show(target: Page) {
        page = target
        pages.forEach { (p, view) -> view.isVisible = p == target }
        when (target) {
            Page.SHOW -> showPage.update()
            Page.SONGS -> songsPage.update()
            Page.SETTINGS -> settingsPage.update()
            else -> {}
        }
        updateStatusBar()
        updateBack()
    }

    private fun openSettings() {
        if (page != Page.SETTINGS) beforeSettings = page
        show(Page.SETTINGS)
    }

    private fun updateBack() {
        back.isEnabled = page != Page.SHOW
    }

    private fun updateStatusBar() {
        WindowCompat.getInsetsController(window, window.decorView).isAppearanceLightStatusBars = page == Page.SHOW && ramp.lightField
    }

    /** The color the wristband falls back to sets every chrome tone, crossfading unless animations are off. */
    private fun onLight(color: Rgb) {
        val from = ramp
        val to = Ramp.of(color)
        rampAnimator?.cancel()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !ValueAnimator.areAnimatorsEnabled()) {
            applyRamp(to)
            return
        }
        rampAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = RAMP_MS
            addUpdateListener { applyRamp(Ramp.mix(from, to, it.animatedValue as Float)) }
            start()
        }
    }

    private fun applyRamp(r: Ramp) {
        ramp = r
        findViewById<View>(R.id.main).setBackgroundColor(r.ground)
        showPage.apply(r)
        songsPage.apply(r)
        manualPage.apply(r)
        settingsPage.apply(r)
        nav.setBackgroundColor(r.nav)
        val states = arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf())
        val items = ColorStateList(states, intArrayOf(r.onPanel, r.onPanelMuted))
        nav.itemIconTintList = items
        nav.itemTextColor = items
        nav.itemActiveIndicatorColor = ColorStateList.valueOf(r.navIndicator)
        updateStatusBar()
    }

    private fun pickImport() {
        importFile.launch(arrayOf("application/json", "text/*", "application/octet-stream"))
    }

    private fun importShow(uri: Uri) {
        try {
            val text = contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() } ?: return
            val shows = controller.library.import(text)
            controller.libraryChanged()
            val bar = Snackbar.make(findViewById(R.id.coordinator), getString(R.string.imported, shows.joinToString()), Snackbar.LENGTH_LONG)
            shows.singleOrNull()?.let { entry ->
                bar.setAction(R.string.play) {
                    controller.play(entry)
                    open(Page.SHOW)
                }
            }
            bar.show()
        } catch (e: Exception) {
            onMessage(getString(R.string.import_failed, e.localizedMessage ?: e.toString()))
        }
    }

    /** The song playing has no show: one from the list becomes its show. */
    private fun pickShow() {
        val title = controller.music.title ?: return
        val entries = controller.library.entries
        MaterialAlertDialogBuilder(this)
            .setTitle(getString(R.string.pick_show_title, title))
            .setItems(entries.map { it.toString() }.toTypedArray()) { _, i -> controller.link(entries[i]) }
            .show()
    }

    private fun pickShare() {
        val entries = controller.library.entries
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.share_pick)
            .setItems(entries.map { it.toString() }.toTypedArray()) { _, i ->
                val entry = entries[i]
                val send = Intent(Intent.ACTION_SEND)
                    .setType("text/plain")
                    .putExtra(Intent.EXTRA_SUBJECT, "$entry.json")
                    .putExtra(Intent.EXTRA_TEXT, controller.library.json(entry))
                startActivity(Intent.createChooser(send, entry.toString()))
            }
            .show()
    }

    private companion object {
        const val TICK_MS = 250L
        const val RAMP_MS = 250L
    }
}
