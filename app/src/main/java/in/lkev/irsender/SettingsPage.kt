package `in`.lkev.irsender

import android.view.View
import android.widget.TextView
import com.google.android.material.appbar.MaterialToolbar
import com.google.android.material.button.MaterialButton
import com.google.android.material.textfield.MaterialAutoCompleteTextView

/** Music app to follow, show files in and out, infrared status. */
class SettingsPage(
    private val root: View,
    private val controller: ShowController,
    onBack: () -> Unit,
    onImport: () -> Unit,
    onShare: () -> Unit,
) {
    val toolbar: MaterialToolbar = root.findViewById(R.id.settingsToolbar)
    private val context = root.context
    private val musicApp: MaterialAutoCompleteTextView = root.findViewById(R.id.musicAppInput)
    private val musicStatus: TextView = root.findViewById(R.id.musicAppStatus)
    private val irStatus: TextView = root.findViewById(R.id.irStatus)

    init {
        toolbar.setNavigationOnClickListener { onBack() }
        root.findViewById<MaterialButton>(R.id.importButton).setOnClickListener { onImport() }
        root.findViewById<MaterialButton>(R.id.shareButton).setOnClickListener { onShare() }
        val apps = controller.apps
        musicApp.setSimpleItems((listOf(context.getString(R.string.music_app_none)) + apps.map { it.label }).toTypedArray())
        musicApp.setOnItemClickListener { _, _, position, _ -> controller.useMusicApp(apps.getOrNull(position - 1)) }
    }

    fun update() {
        val app = controller.music.app
        musicApp.setText(app?.label ?: context.getString(R.string.music_app_none), false)
        val music = controller.music
        musicStatus.text = when {
            app == null -> context.getString(R.string.music_none)
            music.refused -> context.getString(R.string.music_refused, app.label)
            !music.connected -> context.getString(R.string.music_connecting, app.label)
            music.title == null -> context.getString(R.string.music_idle, app.label)
            else -> context.getString(R.string.music_playing, app.label, music.title)
        }
        val sender = controller.sender
        irStatus.text = if (sender.hasEmitter) context.getString(R.string.emitter_ok, sender.carrierRanges) else context.getString(R.string.no_emitter)
    }

    fun apply(r: Ramp) = root.setBackgroundColor(r.ground)
}
