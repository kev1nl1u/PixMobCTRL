package `in`.lkev.irsender

import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.widget.Button
import android.widget.EditText
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.net.toUri
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import kotlin.math.roundToInt

import `in`.lkev.irsender.utils.IRManager

class MainActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContentView(R.layout.activity_main)

        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.main)) { v, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom)
            insets
        }

        val irManager = IRManager(this)

        // Riferimenti UI
        val hexInput = findViewById<EditText>(R.id.hexInput)
        val sendButton = findViewById<Button>(R.id.sendButton)

        // Click su invio HEX
        sendButton.setOnClickListener {
            val inputText = hexInput.text.toString().trim()
            if (inputText.isEmpty()) {
                Toast.makeText(this, "Please enter a hex value", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            if (!irManager.hasIrEmitter()) {
                Toast.makeText(this, "This device has no IR emitter", Toast.LENGTH_LONG).show()
                return@setOnClickListener
            }

            // Parsing + invio in background per ~1s
            Thread {
                try {
                    val (freqHz, patternUs) = parseProntoHex(inputText)
                    if (patternUs.isEmpty()) throw IllegalArgumentException("Empty IR pattern")

                    try {
                        irManager.transmit(freqHz, patternUs)
                    } catch (_: SecurityException) {
                        runOnUiThread {
                            Toast.makeText(this, "Access denied: IR transmit is restricted on this device. Check app permissions or OEM settings.", Toast.LENGTH_LONG).show()
                            openAppSettings()
                        }
                        return@Thread
                    } catch (e: Exception) {
                        runOnUiThread {
                            Toast.makeText(this, "IR transmit failed: ${e.message}", Toast.LENGTH_LONG).show()
                        }
                        return@Thread
                    }
                    runOnUiThread {
                        Toast.makeText(this, "Sent HEX IR at ${freqHz / 1000} kHz", Toast.LENGTH_SHORT).show()
                    }
                } catch (e: IllegalArgumentException) {
                    runOnUiThread {
                        Toast.makeText(this, e.message ?: "Invalid HEX format", Toast.LENGTH_LONG).show()
                    }
                }
            }.start()
        }

        // DEC invio a 38000 Hz
        val decInput = findViewById<EditText>(R.id.decInput)
        val sendDecButton = findViewById<Button>(R.id.sendDecButton)
        sendDecButton.setOnClickListener {
            val inputText = decInput.text.toString().trim()
            if (inputText.isEmpty()) {
                Toast.makeText(this, "Please enter a decimal pattern", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            if (irManager == null || !irManager.hasIrEmitter()) {
                Toast.makeText(this, "This device has no IR emitter", Toast.LENGTH_LONG).show()
                return@setOnClickListener
            }

            val freqHz = 38_000
            // Parsing sicuro: garantisce lunghezza pari e valori > 0
            val patternUsInt = try {
                parseDecPattern(inputText)
            } catch (e: IllegalArgumentException) {
                Toast.makeText(this, e.message ?: "Invalid decimal pattern", Toast.LENGTH_LONG).show()
                return@setOnClickListener
            }
            if (patternUsInt.isEmpty()) {
                Toast.makeText(this, "Pattern is empty", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            // Invio continuo per ~1s
            Thread {
                try {
                    try {
                        irManager.transmit(freqHz, patternUsInt)
                    } catch (_: SecurityException) {
                        runOnUiThread {
                            Toast.makeText(this, "Access denied: IR transmit is restricted on this device. Check app permissions or OEM settings.", Toast.LENGTH_LONG).show()
                            openAppSettings()
                        }
                        return@Thread
                    } catch (e: Exception) {
                        runOnUiThread {
                            Toast.makeText(this, "IR transmit failed: ${e.message}", Toast.LENGTH_LONG).show()
                        }
                        return@Thread
                    }
                    runOnUiThread {
                        Toast.makeText(this, "Sent DEC IR at ${freqHz / 1000} kHz", Toast.LENGTH_SHORT).show()
                    }
                } catch (e: IllegalArgumentException) {
                    runOnUiThread {
                        Toast.makeText(this, e.message ?: "Invalid DEC format", Toast.LENGTH_LONG).show()
                    }
                }
            }.start()
        }
    }

    private fun openAppSettings() {
        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = "package:$packageName".toUri()
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { startActivity(intent) }
    }

    /**
     * Parsing di codici Pronto HEX (formato "0000 ...").
     * Ritorna Pair<frequencyHz, patternMicros>.
     * Regole principali:
     * - Prima word deve essere 0000 (modulated IR)
     * - Seconda word è il divisore di frequenza F; freqHz = 1e6 / (F * 0.241246)
     * - Tutte le word successive (dopo le prime 4) sono durate in unità di cicli; durUs = word * (1e6 / freqHz)
     */
    private fun parseProntoHex(input: String): Pair<Int, IntArray> {
        // Normalizza: separa su spazi, virgole, tab; rimuove prefissi 0x
        val tokens = input
            .replace("\n", " ")
            .replace(",", " ")
            .trim()
            .split(Regex("\\s+"))
            .filter { it.isNotBlank() }
            .map { it.removePrefix("0x").removePrefix("0X") }

        if (tokens.size < 4) throw IllegalArgumentException("HEX too short")

        val words = try {
            tokens.map { it.toInt(16) }
        } catch (_: NumberFormatException) {
            throw IllegalArgumentException("HEX contains invalid numbers")
        }

        val fmt = words[0]
        if (fmt != 0x0000) {
            throw IllegalArgumentException("Only Pronto HEX starting with 0000 is supported")
        }

        val f = words[1]
        if (f <= 0) throw IllegalArgumentException("Invalid frequency word in HEX")

        // Calcolo frequenza portante (Hz)
        val freqHz = (1_000_000.0 / (f * 0.241246)).roundToInt().coerceIn(15000, 60000)

        // Le word[2] e word[3] sono lunghezze intro/repeat (in coppie). Possiamo usare l'intera sequenza residua.
        val rawDurWords = words.drop(4)
        if (rawDurWords.isEmpty()) throw IllegalArgumentException("HEX has no durations")

        val periodUs = 1_000_000.0 / freqHz
        val patternUs = IntArray(rawDurWords.size) { idx ->
            // Converte ciascuna word in microsecondi (arrotondata)
            val w = rawDurWords[idx]
            val us = (w * periodUs).roundToInt()
            us.coerceAtLeast(1) // evita zeri
        }

        return Pair(freqHz, patternUs)
    }

    /**
     * Parsing pattern DEC in microsecondi: supporta separatori spazio, virgola o newline.
     * Se numero di elementi è dispari, aggiunge un breve spazio (1µs) in coda per rispettare l'alternanza on/off.
     */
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
