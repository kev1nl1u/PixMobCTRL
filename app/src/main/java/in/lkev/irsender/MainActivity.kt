package `in`.lkev.irsender

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.util.Log
import android.widget.Button
import android.widget.TextView
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.net.toUri
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken

import `in`.lkev.irsender.utils.IRManager

class MainActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContentView(R.layout.activity_main)

        val log = findViewById<TextView>(R.id.logTextView)

        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.main)) { v, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom)
            insets
        }

        val irManager = IRManager(this)

        val sendDecButton = findViewById<Button>(R.id.sendDecButton)
        val decInput = findViewById<android.widget.EditText>(R.id.decInput)
        sendDecButton.setOnClickListener {
            if (!irManager.hasIrEmitter()) {
                Toast.makeText(this, "This device has no IR emitter", Toast.LENGTH_LONG).show()
                return@setOnClickListener
            }
            val inputText = decInput.text.toString().trim()
            if (inputText.isEmpty()) {
                Toast.makeText(this, "Please enter a decimal pattern", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            val freqHz = 38_000
            val patternUsInt = try {
                parseDecPattern(inputText)
            } catch (e: IllegalArgumentException) {
                Toast.makeText(this, e.localizedMessage ?: e.toString(), Toast.LENGTH_LONG).show()
                return@setOnClickListener
            }
            if (patternUsInt.isEmpty()) {
                Toast.makeText(this, "Pattern is empty", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            Thread {
                try {
                    try {
                        irManager.transmit(freqHz, patternUsInt, log)

                    } catch (_: SecurityException) {
                        runOnUiThread {
                            Toast.makeText(this, "Access denied: IR transmit is restricted on this device. Check app permissions or OEM settings.", Toast.LENGTH_LONG).show()
                            openAppSettings()
                        }
                        return@Thread
                    } catch (e: Exception) {
                        Log.e("IRSender", "IR transmit failed", e)
                        runOnUiThread {
                            Toast.makeText(this, "IR transmit failed: ${e.localizedMessage ?: e.toString()}", Toast.LENGTH_LONG).show()
                        }
                        return@Thread
                    }
                    runOnUiThread {
                        Toast.makeText(this, "Sent DEC IR at ${freqHz / 1000} kHz", Toast.LENGTH_SHORT).show()
                    }
                } catch (e: IllegalArgumentException) {
                    Log.e("IRSender", "Invalid DEC format", e)
                    runOnUiThread {
                        Toast.makeText(this, e.localizedMessage ?: e.toString(), Toast.LENGTH_LONG).show()
                    }
                }
            }.start()

        }

        val sendHigherPower = findViewById<Button>(R.id.sendHigherPower)
        sendHigherPower.setOnClickListener {
            if (!irManager.hasIrEmitter()) {
                Toast.makeText(this, "This device has no IR emitter", Toast.LENGTH_LONG).show()
                return@setOnClickListener
            }

            val freqHz = 38_000

            try {
                // read assets/json/Coldplay - Higher Power.json
                val songs = loadSongsFromAssets(this, "Coldplay - Higher Power.json")
                if (songs.isEmpty()) {
                    Toast.makeText(this, "Nessuna canzone trovata nel JSON", Toast.LENGTH_LONG).show()
                    return@setOnClickListener
                }
                val song = songs[0]
                // temp hard coded
                val firstSequence = song.pixmob_ir[0]
                val secondSequence = song.pixmob_ir[1]
                val thirdSequence = song.pixmob_ir[2]
                val startSequence = song.pixmob_ir[3]
                irManager.transmit(freqHz, firstSequence.toIntArray(), log)
                Thread.sleep(1000)
                irManager.transmit(freqHz, secondSequence.toIntArray(), log)
                Thread.sleep(1000)
                irManager.transmit(freqHz, thirdSequence.toIntArray(), log)
                Thread.sleep(1000)
                irManager.transmit(freqHz, startSequence.toIntArray(), log)
                Toast.makeText(this, "Playing ${song.title}", Toast.LENGTH_LONG).show()
            } catch (e: Exception) {
                Log.e("IRSender", "Errore nel parsing/lettura JSON", e)
                Toast.makeText(this, e.localizedMessage ?: e.toString(), Toast.LENGTH_LONG).show()
            }
        }

        val clearLogButton = findViewById<Button>(R.id.clearLogButton)
        clearLogButton.setOnClickListener {
            log.text = ""
        }


    }

    private fun openAppSettings() {
        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = "package:$packageName".toUri()
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { startActivity(intent) }
    }

    private fun loadSongsFromAssets(context: Context, fileName: String): List<Song> {
        val jsonString = context.assets.open("json/$fileName")
            .bufferedReader()
            .use { it.readText() }

        val gson = Gson()
        val type = object : TypeToken<List<Song>>() {}.type
        return gson.fromJson(jsonString, type)
    }

    private fun parseDecPattern(input: String): IntArray {
        val tokens = input
            .replace("\n", " ")
            .replace(",", " ")
            .trim()
            .split(Regex("\\s+"))
            .filter { it.isNotBlank() }
        if (tokens.isEmpty()) throw IllegalArgumentException("No numbers provided")
        if (tokens.size > 4096) throw IllegalArgumentException("Pattern too long")

        val values = ArrayList<Int>(tokens.size + 1)
        for (t in tokens) {
            val n = try { t.toLong() } catch (_: NumberFormatException) { throw IllegalArgumentException("Invalid number: $t") }
            if (n <= 0) throw IllegalArgumentException("Durations must be > 0: $t")
            // Limitiamo a un range ragionevole per evitare overflow int e valori assurdi
            val clamped = n.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
            values.add(clamped)
        }
        if (values.size % 2 != 0) {
            values.add(1) // aggiunge un breve spazio per chiudere il pattern
        }
        return values.toIntArray()
    }

}