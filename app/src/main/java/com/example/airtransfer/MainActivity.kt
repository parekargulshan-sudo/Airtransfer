package com.example.airtransfer

import android.app.AlertDialog
import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.net.wifi.WifiManager
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import android.view.Gravity
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import java.io.DataInputStream
import java.io.DataOutputStream
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

class MainActivity : ComponentActivity() {
    private val workers = Executors.newCachedThreadPool()
    @Volatile private var server: ServerSocket? = null
    private var fileUri: Uri? = null
    private var fileName = ""
    private var fileSize = -1L
    private lateinit var info: TextView
    private lateinit var ipInput: EditText

    private val picker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            fileUri = uri
            fileName = displayName(uri)
            fileSize = displaySize(uri)
            info.text = "Selected: " + fileName + "\n" + readableSize(fileSize)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(28, 36, 28, 28)
            setBackgroundColor(0xFFF5F7FB.toInt())
        }
        layout.addView(TextView(this).apply {
            text = "AirTransfer"
            textSize = 30f
            gravity = Gravity.CENTER
            setTextColor(0xFF14213D.toInt())
        })
        layout.addView(TextView(this).apply {
            text = "Local wireless file sharing"
            textSize = 15f
            gravity = Gravity.CENTER
        })
        info = TextView(this).apply {
            text = "Connect both phones to the same Wi-Fi network. Internet is not needed."
            textSize = 14f
            gravity = Gravity.CENTER
            setPadding(8, 24, 8, 24)
        }
        layout.addView(info)
        layout.addView(button("1. Choose file") { picker.launch(arrayOf("*/*")) })
        ipInput = EditText(this).apply {
            hint = "Receiver IP address"
            singleLine = true
        }
        layout.addView(ipInput)
        layout.addView(button("2. Send file") { sendFile() })
        layout.addView(button("Start receiving") { startReceiving() })
        layout.addView(button("Show my Wi-Fi IP") {
            info.text = "Receiver IP: " + (wifiIp() ?: "Connect to Wi-Fi") + "\nPort: 8988"
        })
        setContentView(layout)
    }

    private fun button(label: String, action: () -> Unit) =
        Button(this).apply { text = label; isAllCaps = false; setOnClickListener { action() } }

    private fun startReceiving() {
        if (server != null) {
            info.text = "Already waiting for files on port 8988."
            return
        }
        workers.execute {
            try {
                val listener = ServerSocket(8988)
                server = listener
                runOnUiThread {
                    info.text = "Waiting for incoming file…\nIP: " + (wifiIp() ?: "Wi-Fi unavailable") + "\nPort: 8988"
                }
                while (!listener.isClosed) receiveOne(listener.accept())
            } catch (e: Exception) {
                runOnUiThread { info.text = "Receiver stopped: " + e.message }
            }
        }
    }

    private fun receiveOne(socket: Socket) {
        socket.use { s ->
            try {
                val input = DataInputStream(s.getInputStream())
                val output = DataOutputStream(s.getOutputStream())
                val name = input.readUTF().take(180)
                val length = input.readLong()
                val accept = confirmFile(name, length)
                output.writeUTF(if (accept) "ACCEPT" else "REJECT")
                output.flush()
                if (!accept) return

                val values = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, "AirTransfer_" + name)
                    put(MediaStore.Downloads.MIME_TYPE, "application/octet-stream")
                    put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/AirTransfer")
                    put(MediaStore.Downloads.IS_PENDING, 1)
                }
                val target = contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                    ?: error("Cannot create file in Downloads")
                try {
                    val digest = java.security.MessageDigest.getInstance("SHA-256")
                    contentResolver.openOutputStream(target)?.use { out ->
                        val buffer = ByteArray(64 * 1024)
                        var left = length
                        while (left > 0) {
                            val n = input.read(buffer, 0, minOf(buffer.size.toLong(), left).toInt())
                            if (n < 0) error("Transfer interrupted")
                            out.write(buffer, 0, n)
                            digest.update(buffer, 0, n)
                            left -= n
                        }
                    } ?: error("Cannot write received file")
                    val receivedDigest = ByteArray(32)
                    input.readFully(receivedDigest)
                    if (!java.security.MessageDigest.isEqual(digest.digest(), receivedDigest)) {
                        error("File integrity check failed")
                    }
                    contentResolver.update(target, ContentValues().apply {
                        put(MediaStore.Downloads.IS_PENDING, 0)
                    }, null, null)
                    output.writeUTF("COMPLETE")
                    output.flush()
                    runOnUiThread { info.text = "Received and verified: " + name + "\nSaved in Downloads/AirTransfer" }
                } catch (e: Exception) {
                    contentResolver.delete(target, null, null)
                    throw e
                }
            } catch (e: Exception) {
                runOnUiThread { info.text = "Receive error: " + e.message }
            }
        }
    }

    private fun confirmFile(name: String, length: Long): Boolean {
        val latch = CountDownLatch(1)
        var accepted = false
        runOnUiThread {
            AlertDialog.Builder(this)
                .setTitle("Incoming file")
                .setMessage(name + "\n" + readableSize(length) + "\n\nAccept this file?")
                .setPositiveButton("Accept") { _, _ -> accepted = true; latch.countDown() }
                .setNegativeButton("Reject") { _, _ -> latch.countDown() }
                .setOnCancelListener { latch.countDown() }
                .show()
        }
        latch.await(5, TimeUnit.MINUTES)
        return accepted
    }

    private fun sendFile() {
        val uri = fileUri
        val ip = ipInput.text.toString().trim()
        if (uri == null) { info.text = "Choose a file first."; return }
        if (ip.isBlank()) { info.text = "Enter the receiver's Wi-Fi IP address."; return }
        if (fileSize < 0) { info.text = "Could not read file size. Choose another file."; return }

        info.text = "Connecting to " + ip + "…"
        workers.execute {
            try {
                Socket(ip, 8988).use { socket ->
                    socket.soTimeout = 30_000
                    val out = DataOutputStream(socket.getOutputStream())
                    val input = DataInputStream(socket.getInputStream())
                    out.writeUTF(fileName)
                    out.writeLong(fileSize)
                    out.flush()
                    if (input.readUTF() != "ACCEPT") error("Receiver rejected the file")
                    val digest = java.security.MessageDigest.getInstance("SHA-256")
                    contentResolver.openInputStream(uri)?.use { source ->
                        val buffer = ByteArray(64 * 1024)
                        var sent = 0L
                        while (true) {
                            val n = source.read(buffer)
                            if (n < 0) break
                            out.write(buffer, 0, n)
                            digest.update(buffer, 0, n)
                            sent += n
                            val pct = if (fileSize > 0) (sent * 100 / fileSize).toInt() else 100
                            runOnUiThread { info.text = "Sending " + fileName + " — " + pct + "%" }
                        }
                        out.write(digest.digest())
                        out.flush()
                        if (input.readUTF() != "COMPLETE") error("Receiver could not verify the file")
                    } ?: error("Cannot read selected file")
                }
                runOnUiThread { info.text = "Sent successfully: " + fileName }
            } catch (e: Exception) {
                runOnUiThread { info.text = "Send error: " + e.message }
            }
        }
    }

    private fun displayName(uri: Uri): String {
        contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
            if (it.moveToFirst()) return it.getString(0) ?: "shared_file"
        }
        return "shared_file"
    }

    private fun displaySize(uri: Uri): Long {
        contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.SIZE), null, null, null)?.use {
            if (it.moveToFirst() && !it.isNull(0)) return it.getLong(0)
        }
        return -1L
    }

    private fun wifiIp(): String? {
        val wifi = applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
        val value = wifi.connectionInfo.ipAddress
        if (value == 0) return null
        return listOf(value and 255, value shr 8 and 255, value shr 16 and 255, value shr 24 and 255)
            .joinToString(".")
    }

    private fun readableSize(bytes: Long): String = when {
        bytes < 0 -> "Unknown size"
        bytes < 1024 -> "$bytes B"
        bytes < 1024 * 1024 -> "%.1f KB".format(bytes / 1024.0)
        else -> "%.1f MB".format(bytes / (1024.0 * 1024.0))
    }

    override fun onDestroy() {
        try { server?.close() } catch (_: Exception) {}
        workers.shutdownNow()
        super.onDestroy()
    }
}
