package org.levimc.launcher.core.rustclient

import android.util.Log
import org.levimc.launcher.rust.RustCore
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetSocketAddress
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.roundToInt

/**
 * v1.8.65: Real ping source for the Rust HUD.
 *
 * Bedrock servers speak RakNet over UDP (default port 19132), so a TCP connect
 * probe cannot measure them. This sends a RakNet unconnected ping (0x01) and
 * times the unconnected pong (0x1C). Samples are EMA-smoothed and pushed into
 * RustCore.pushPing; the Rust PingMeter keeps the rolling average.
 * No address -> no data. Local world -> "Yerel". Never invents a number.
 *
 * Coords/reach have no launcher-side data source (verified: InbuiltModsNative
 * and the nativemod package expose no position/reach/ping getters), so the
 * overlay shows an explicit "veri kaynağı yok" message for them.
 */
object HudDataBridge {
    private const val TAG = "HudDataBridge"
    private const val INTERVAL_MS = 2000L
    private const val TIMEOUT_MS = 1500
    private const val EMA_ALPHA = 0.4f

    private val MAGIC = byteArrayOf(
        0x00, 0xff.toByte(), 0xff.toByte(), 0x00,
        0xfe.toByte(), 0xfe.toByte(), 0xfe.toByte(), 0xfe.toByte(),
        0xfd.toByte(), 0xfd.toByte(), 0xfd.toByte(), 0xfd.toByte(),
        0x12, 0x34, 0x56, 0x78
    )

    @Volatile private var running = false
    private var thread: Thread? = null
    private var ema = -1f
    private var fails = 0

    fun start() {
        if (running) return
        running = true
        ema = -1f
        fails = 0
        thread = Thread({
            while (running) {
                runCatching { probeOnce() }.onFailure { Log.w(TAG, "ping probe error", it) }
                var slept = 0L
                while (running && slept < INTERVAL_MS) {
                    Thread.sleep(100)
                    slept += 100
                }
            }
        }, "rust-ping-probe").apply {
            isDaemon = true
            start()
        }
    }

    fun stop() {
        running = false
        thread = null
    }

    fun isLocalWorld(): Boolean =
        RustOverlaySettings.getBool("ping", "local_world", false)

    fun hasAddress(): Boolean = parseAddress() != null

    private fun parseAddress(): InetSocketAddress? {
        val raw = RustOverlaySettings.getString("ping", "server_address", "").trim()
        if (raw.isEmpty()) return null
        return runCatching {
            val host = raw.substringBeforeLast(":", raw)
            val port = if (raw.contains(":")) raw.substringAfterLast(":").toIntOrNull() ?: 19132 else 19132
            InetSocketAddress(host, port.coerceIn(1, 65535))
        }.getOrNull()
    }

    private fun probeOnce() {
        if (isLocalWorld()) return
        val addr = parseAddress() ?: return
        val rtt = rakNetPing(addr)
        if (rtt == null) {
            fails++
            if (fails >= 3) ema = -1f
            return
        }
        fails = 0
        ema = if (ema < 0) rtt.toFloat() else ema * (1 - EMA_ALPHA) + rtt * EMA_ALPHA
        if (RustCore.isAvailable()) RustCore.pushPing(ema.roundToInt().coerceIn(0, 60000))
    }

    private fun rakNetPing(addr: InetSocketAddress): Long? = try {
        DatagramSocket().use { socket ->
            socket.soTimeout = TIMEOUT_MS
            val t0 = System.nanoTime()
            val buf = ByteBuffer.allocate(33).order(ByteOrder.BIG_ENDIAN)
            buf.put(0x01.toByte())
            buf.putLong(System.currentTimeMillis())
            buf.put(MAGIC)
            buf.putLong(0L)
            socket.send(DatagramPacket(buf.array(), 33, addr))
            val resp = DatagramPacket(ByteArray(2048), 2048)
            socket.receive(resp)
            if (resp.length > 0 && resp.data[0] == 0x1C.toByte()) {
                (System.nanoTime() - t0) / 1_000_000
            } else null
        }
    } catch (e: Exception) {
        null
    }
}
