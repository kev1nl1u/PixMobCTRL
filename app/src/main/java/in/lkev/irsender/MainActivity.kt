package `in`.lkev.irsender

import android.Manifest
import android.animation.ValueAnimator
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.ArrayAdapter
import androidx.activity.OnBackPressedCallback
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.edit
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
        override fun handleOnBackPressed() {
            if (page == Page.SONGS && songsPage.clearSearch()) return
            open(if (page == Page.SETTINGS) beforeSettings else Page.SHOW)
        }
    }
    private val importFile = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let(::importShow) }

    /** The song tapped, while the person answers about notifications. */
    private var asking: ShowLibrary.Entry? = null
    private val askNotifications = registerForActivityResult(ActivityResultContracts.RequestPermission()) {
        asking?.let(::play)
        asking = null
    }

    /** When music last played, with another app in front. */
    private var quietSince = 0L
    private val watch = object : Runnable {
        override fun run() {
            val now = SystemClock.elapsedRealtime()
            if (controller.music.isPlaying) quietSince = now
            if (now - quietSince < QUIET_MS) ui.postDelayed(this, WATCH_MS) else stopLights()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContentView(R.layout.activity_main)

        controller = ShowController(this, this)
        val openSettings = { openSettings() }
        val spotifyOption: () -> Unit = { controller.music.spotify?.openOption() }
        showPage = ShowPage(findViewById(R.id.pageShow), controller, { open(Page.SONGS) }, ::pickShow, spotifyOption, ::pickOutput, openSettings)
        songsPage = SongsPage(findViewById(R.id.pageSongs), controller, openSettings, ::pickImport, ::play)
        manualPage = ManualPage(findViewById(R.id.pageManual), controller, openSettings, ::onMessage)
        settingsPage = SettingsPage(findViewById(R.id.pageSettings), controller, { open(beforeSettings) }, spotifyOption, ::pickImport, ::pickShare)
        nav = findViewById(R.id.nav)
        pages = mapOf(
            Page.SHOW to findViewById(R.id.pageShow),
            Page.SONGS to findViewById(R.id.pageSongs),
            Page.MANUAL to findViewById(R.id.pageManual),
            Page.SETTINGS to findViewById(R.id.pageSettings),
        )

        val toolbars = listOf(showPage.toolbar, songsPage.toolbar, manualPage.toolbar, settingsPage.toolbar)
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.main)) { main, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            toolbars.forEach { it.updatePadding(top = bars.top, left = bars.left, right = bars.right) }
            val keyboard = insets.getInsets(WindowInsetsCompat.Type.ime()).bottom
            if (keyboard == 0 && !nav.isVisible) main.findFocus()?.clearFocus()
            nav.isVisible = keyboard == 0
            main.updatePadding(bottom = keyboard)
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
        ui.removeCallbacks(watch)
        LightsService.stop(this)
        controller.resume()
        ui.post(tick)
    }

    /** The lights go on with another app in front, kept by [LightsService]. */
    override fun onPause() {
        ui.removeCallbacks(tick)
        if (controller.music.connected && !isFinishing && !isChangingConfigurations) {
            LightsService.start(this, controller.music.app?.label.orEmpty(), ::stopLights)
            quietSince = SystemClock.elapsedRealtime()
            ui.postDelayed(watch, WATCH_MS)
        }
        super.onPause()
    }

    override fun onDestroy() {
        ui.removeCallbacks(watch)
        LightsService.stop(this)
        rampAnimator?.cancel()
        controller.destroy()
        super.onDestroy()
    }

    /** Stop in the notification, or no music for a while: lights out until the app is opened. */
    private fun stopLights() {
        ui.removeCallbacks(watch)
        LightsService.stop(this)
        controller.stop()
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

    override fun onMessage(text: String) = snackbar(text).show()

    private fun snackbar(text: String) = Snackbar.make(findViewById(R.id.coordinator), text, Snackbar.LENGTH_LONG).apply {
        // the coordinator already ends above the bar and the keyboard
        ViewCompat.setOnApplyWindowInsetsListener(view) { _, insets -> insets }
    }

    /** Plays the song of [entry]. Before Spotify first covers the app, asks for the notification that stops the lights. */
    private fun play(entry: ShowLibrary.Entry) {
        val prefs = getPreferences(MODE_PRIVATE)
        if (controller.music.spotify != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !prefs.getBoolean(PREF_ASKED, false) &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            prefs.edit { putBoolean(PREF_ASKED, true) }
            asking = entry
            askNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
            return
        }
        controller.play(entry)
        songsPage.clearSearch()
        open(Page.SHOW)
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
        WindowCompat.getInsetsController(window, window.decorView).hide(WindowInsetsCompat.Type.ime())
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
        WindowCompat.getInsetsController(window, window.decorView).isAppearanceLightStatusBars = page == Page.SHOW && ramp.lightTop
    }

    /** The color the wristband falls back to sets every chrome tone, crossfading unless animations are off. */
    private fun onLight(color: Rgb, top: Rgb) {
        val from = ramp
        val to = Ramp.of(color, top)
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
            val bar = snackbar(getString(R.string.imported, shows.joinToString()))
            shows.singleOrNull()?.let { entry ->
                bar.setAction(R.string.play) { play(entry) }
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

    /** Where Symfonium plays: this phone, or a Chromecast found while the list is open. */
    private fun pickOutput() {
        var found = emptyList<CastDevices.Device>()
        var searching = true
        val dialog = MaterialAlertDialogBuilder(this)
        // this phone, then the Chromecasts; until one shows up, a note that is not a choice
        val rows = object : ArrayAdapter<String>(dialog.context, R.layout.item_choice) {
            override fun areAllItemsEnabled() = false

            override fun isEnabled(position: Int) = position <= found.size

            override fun getView(position: Int, convertView: View?, parent: ViewGroup) =
                super.getView(position, convertView, parent).apply { isEnabled = isEnabled(position) }
        }
        lateinit var devices: CastDevices
        fun list() {
            found = devices.devices
            rows.clear()
            rows.add(getString(R.string.this_phone))
            rows.addAll(found.map { it.name })
            if (found.isEmpty()) rows.add(getString(if (searching) R.string.cast_searching else R.string.cast_none))
        }
        devices = CastDevices(this, ::list)
        list()
        val stopSearching = Runnable {
            searching = false
            list()
        }
        dialog.setTitle(R.string.play_on)
            .setAdapter(rows) { _, i ->
                val device = found.getOrNull(i - 1)
                controller.music.playOn(device?.id)
                onMessage(if (device == null) getString(R.string.cast_local) else getString(R.string.cast_switching, device.name))
            }
            .setOnDismissListener {
                devices.stop()
                ui.removeCallbacks(stopSearching)
            }
            .show()
        devices.start()
        ui.postDelayed(stopSearching, CAST_SEARCH_MS)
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
        const val PREF_ASKED = "asked_notifications"

        /** With another app in front and no music this long, the lights go out. */
        const val QUIET_MS = 600_000L
        const val WATCH_MS = 60_000L

        /** How long the Play on list looks for Chromecasts before saying there are none. */
        const val CAST_SEARCH_MS = 10_000L
    }
}
