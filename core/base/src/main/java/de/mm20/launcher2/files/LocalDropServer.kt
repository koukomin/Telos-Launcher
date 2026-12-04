package de.mm20.launcher2.files

import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.Closeable
import java.io.EOFException
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.net.Inet4Address
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketTimeoutException
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Semaphore
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.concurrent.thread

/** A short-lived HTTP/1.1 endpoint on one explicit Wi-Fi IPv4 address. */
class LocalDropServer(
    private val address: Inet4Address,
    private val prefix: Int,
    files: List<File>,
    private val directory: File,
    private val onText: (String) -> Unit,
    private val onReceived: () -> Unit,
) : Closeable {
    init {
        require(isLocalDropAddress(address) && prefix in 8..32)
        require(directory.isDirectory && directory.absoluteFile == directory.canonicalFile)
    }

    private val shared = files.map {
        require(it.absoluteFile == it.canonicalFile && (it.isFile || it.isDirectory))
        it
    }
    private val random = SecureRandom()
    private val pin = (100000 + random.nextInt(900000)).toString().toCharArray()
    private val token = ByteArray(24).also(random::nextBytes).let {
        try { Base64.getUrlEncoder().withoutPadding().encodeToString(it).toCharArray() } finally { it.fill(0) }
    }
    private val server = ServerSocket(0, 4, address).apply { soTimeout = 1_000 }
    private val stopped = AtomicBoolean()
    private val clients = ConcurrentHashMap.newKeySet<Socket>()
    private val slots = Semaphore(3)
    private val failures = AtomicInteger()
    private val lastActivity = AtomicLong(System.nanoTime())
    private val bytes = AtomicLong()
    private val upload = Semaphore(1)

    val pinDisplay get() = String(pin)
    val url get() = "http://$authority/drop/${String(token)}"
    val bytesTransferred get() = bytes.get()
    val isClosed get() = stopped.get()
    private val authority get() = "${address.hostAddress}:${server.localPort}"

    init {
        thread(name = "Telos LocalDrop listener", isDaemon = true) {
            try {
                while (!isClosed && System.nanoTime() - lastActivity.get() < IDLE_NANOS) {
                    val socket = try { server.accept() } catch (_: SocketTimeoutException) { continue }
                    if (!localDropSameSubnet(address, socket.inetAddress, prefix) || !slots.tryAcquire()) {
                        socket.close()
                        continue
                    }
                    clients += socket
                    if (isClosed) socket.close()
                    thread(name = "Telos LocalDrop connection", isDaemon = true) {
                        try {
                            socket.use { socket.soTimeout = 15_000; serve(socket) }
                        } catch (_: Exception) {
                            // A disconnected or invalid peer never stops any other transfer.
                        } finally {
                            clients -= socket
                            slots.release()
                        }
                    }
                }
            } finally { close() }
        }
    }

    override fun close() {
        if (!stopped.compareAndSet(false, true)) return
        runCatching { server.close() }
        clients.forEach { runCatching { it.close() } }
        pin.fill('\u0000')
        token.fill('\u0000')
    }

    private fun serve(socket: Socket) {
        val input = BufferedInputStream(socket.getInputStream())
        val output = BufferedOutputStream(socket.getOutputStream())
        val request = readLine(input)?.split(' ') ?: return
        if (request.size != 3 || request[2] !in setOf("HTTP/1.0", "HTTP/1.1")) return
        val headers = mutableMapOf<String, String>()
        var headerBytes = 0
        while (true) {
            val line = readLine(input) ?: return
            if (line.isEmpty()) break
            headerBytes += line.length
            if (headerBytes > 16_384 || ':' !in line) return
            val key = line.substringBefore(':').lowercase(java.util.Locale.ROOT)
            if (headers.put(key, line.substringAfter(':').trim()) != null) return
        }
        if (headers["host"] != authority || headers.containsKey("transfer-encoding")) {
            respond(output, "400 Bad Request"); return
        }
        val path = request[1].split('/')
        if (path.size !in 3..4 || path[0].isNotEmpty() || path[1] != "drop" ||
            !localDropEquals(token, path[2])) {
            respond(output, "404 Not Found"); return
        }
        if (!localDropPinMatches(pin, headers["authorization"])) {
            if (failures.incrementAndGet() >= 12) {
                respond(output, "429 Too Many Requests")
                close()
            } else respond(output, "401 Unauthorized", extra = "WWW-Authenticate: Basic realm=\"Telos LocalDrop\"\r\n")
            return
        }
        touch()
        val route = path.getOrNull(3)
        when {
            request[0] == "GET" && route == null -> {
                val html = page().toByteArray(Charsets.UTF_8)
                respond(output, "200 OK", "text/html; charset=utf-8", html.size.toLong()) { output.write(html) }
            }
            request[0] == "GET" && route?.toIntOrNull() != null -> {
                val file = shared.getOrNull(checkNotNull(route).toInt()) ?: run { respond(output, "404 Not Found"); return }
                if (!safeSource(file)) { respond(output, "404 Not Found"); return }
                val name = if (file.isDirectory) "${file.name}.zip" else file.name
                val disposition = "Content-Disposition: attachment; filename=\"download\"; filename*=UTF-8''${encodedName(name)}\r\n"
                if (file.isDirectory) respond(output, "200 OK", "application/zip", extra = disposition) {
                    val keepOutput = object : java.io.FilterOutputStream(output) {
                        override fun write(buffer: ByteArray, offset: Int, length: Int) = out.write(buffer, offset, length)
                        override fun close() = Unit
                    }
                    ZipOutputStream(keepOutput).use { zip -> zipDirectory(file, file, zip, 0) }
                } else Files.newInputStream(file.toPath(), NOFOLLOW_LINKS).use { source ->
                    val count = file.length()
                    respond(output, "200 OK", "application/octet-stream", count, disposition) { transfer(source, output, count) }
                }
            }
            request[0] == "POST" && route in setOf("upload", "text") -> {
                if (headers["origin"] != "http://$authority") { respond(output, "403 Forbidden"); return }
                val size = headers["content-length"]?.toLongOrNull() ?: -1
                if (route == "text") {
                    if (size !in 1..16_384) { respond(output, "413 Payload Too Large"); return }
                    val payload = ByteArray(size.toInt())
                    java.io.DataInputStream(input).readFully(payload)
                    touch()
                    onText(payload.toString(Charsets.UTF_8))
                } else if (!saveUpload(input, output, headers["x-telos-filename"], size)) return
                respond(output, "204 No Content")
            }
            else -> respond(output, "404 Not Found")
        }
    }

    private fun saveUpload(input: InputStream, output: OutputStream, encoded: String?, size: Long): Boolean {
        val name = encoded?.let { runCatching { java.net.URLDecoder.decode(it, "UTF-8") }.getOrNull() }
            ?.let(::localDropFilename)
        if (name == null || directory.absoluteFile != directory.canonicalFile || !directory.isDirectory) {
            respond(output, "400 Bad Request"); return false
        }
        if (size !in 0..MAX_UPLOAD || size > directory.usableSpace) {
            respond(output, "413 Payload Too Large"); return false
        }
        if (!upload.tryAcquire()) { respond(output, "503 Service Unavailable"); return false }
        try {
            val destination = File(directory, name)
            val staged = File.createTempFile(".localdrop-", ".tmp", directory)
            try {
                staged.outputStream().use { transfer(input, it, size); it.fd.sync() }
                check(!isClosed && directory.absoluteFile == directory.canonicalFile)
                try {
                    Files.move(staged.toPath(), destination.toPath())
                } catch (_: java.nio.file.FileAlreadyExistsException) {
                    respond(output, "409 Conflict"); return false
                }
                onReceived()
                return true
            } finally { staged.delete() }
        } finally { upload.release() }
    }

    private fun zipDirectory(root: File, entry: File, zip: ZipOutputStream, depth: Int) {
        if (entry.isDirectory && (File(entry, "masterkey.cryptomator").exists() || entry.name == "Android")) return
        if (depth > 48 || !safeSource(entry) || !entry.canonicalPath.startsWith(root.canonicalPath + File.separator) && entry != root) return
        val name = entry.relativeTo(root.parentFile ?: return).invariantSeparatorsPath
        if (name.split('/').any { localDropFilename(it) == null }) return
        if (entry.isDirectory) {
            zip.putNextEntry(ZipEntry("$name/"))
            zip.closeEntry()
            entry.listFiles()?.forEach { zipDirectory(root, it, zip, depth + 1) }
        } else {
            zip.putNextEntry(ZipEntry(name))
            Files.newInputStream(entry.toPath(), NOFOLLOW_LINKS).use { transfer(it, zip, entry.length()) }
            zip.closeEntry()
        }
    }

    private fun safeSource(file: File): Boolean =
        file.absoluteFile == file.canonicalFile && (file.isFile || file.isDirectory)

    private fun transfer(input: InputStream, output: OutputStream, size: Long) {
        val buffer = ByteArray(64 * 1024)
        var remaining = size
        while (remaining > 0) {
            if (isClosed) throw EOFException()
            val n = input.read(buffer, 0, minOf(remaining, buffer.size.toLong()).toInt())
            if (n < 0) throw EOFException()
            output.write(buffer, 0, n)
            remaining -= n
            bytes.addAndGet(n.toLong())
            touch()
        }
    }

    private fun touch() { lastActivity.set(System.nanoTime()) }

    private fun respond(output: OutputStream, status: String, mime: String = "text/plain", length: Long? = 0,
                        extra: String = "", body: () -> Unit = {}) {
        val headers = "HTTP/1.1 $status\r\nContent-Type: $mime\r\nConnection: close\r\n" +
            "Cache-Control: no-store\r\nReferrer-Policy: no-referrer\r\nX-Content-Type-Options: nosniff\r\n" +
            "X-Frame-Options: DENY\r\nContent-Security-Policy: default-src 'none'; script-src 'unsafe-inline'; style-src 'unsafe-inline'; connect-src 'self'; base-uri 'none'\r\n" +
            (length?.let { "Content-Length: $it\r\n" } ?: "") + extra + "\r\n"
        output.write(headers.toByteArray(Charsets.US_ASCII))
        body()
        output.flush()
    }

    private fun page(): String {
        val links = shared.mapIndexed { i, file ->
            "<li><a href=\"${url}/$i\">${escape(file.name)}</a></li>"
        }.joinToString("")
        return """<!doctype html><meta charset="utf-8"><meta name="viewport" content="width=device-width">
<title>Telos LocalDrop</title><style>body{background:#12151c;color:#ecf0f8;font:1rem system-ui;max-width:45rem;margin:auto;padding:1.5rem}a{color:#86e2ef}section{border:1px solid #495a69;padding:1rem;margin:1rem 0}textarea{width:100%;min-height:6rem}button{padding:.6rem;margin-top:.5rem}li{margin:.5rem 0;overflow-wrap:anywhere}</style>
<h1>Telos LocalDrop</h1><section><h2>Download</h2><ul>$links</ul></section>
<section><h2>Send files</h2><input id="files" type="file" multiple><button id="upload">Upload</button></section>
<section><h2>Send text</h2><textarea id="text" maxlength="4000"></textarea><button id="send">Send text</button></section><p id="status" role="status"></p>
<script>
const status=document.getElementById('status');
async function post(kind,body,headers){const response=await fetch(location.pathname+'/'+kind,{method:'POST',body,headers});if(!response.ok)throw Error(response.status);}
async function transfer(button,action){button.disabled=true;try{await action();status.textContent='Sent';}catch(e){status.textContent='Transfer failed';}finally{button.disabled=false;}}
document.getElementById('upload').onclick=e=>transfer(e.currentTarget,async()=>{const files=document.getElementById('files').files;if(!files.length)throw Error();for(const f of files){status.textContent=f.name;await post('upload',f,{'X-Telos-Filename':encodeURIComponent(f.name)});}});
document.getElementById('send').onclick=e=>transfer(e.currentTarget,()=>post('text',document.getElementById('text').value));
</script>"""
    }

    companion object {
        private const val IDLE_NANOS = 15L * 60 * 1_000_000_000
        private const val MAX_UPLOAD = 32L * 1024 * 1024 * 1024
        private fun readLine(input: InputStream): String? {
            val line = StringBuilder()
            while (line.length < 4096) {
                val byte = input.read()
                if (byte == -1) return null
                if (byte == 10) return line.toString().removeSuffix("\r")
                if (byte < 32 && byte != 13 || byte > 126) return null
                line.append(byte.toChar())
            }
            return null
        }
        private fun escape(value: String) = value.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
        private fun encodedName(name: String) = java.net.URLEncoder.encode(name, "UTF-8").replace("+", "%20")
    }
}

internal fun localDropFilename(name: String): String? = name.takeIf {
    it.isNotBlank() && it !in setOf(".", "..") && !it.startsWith('.') &&
        it.toByteArray(Charsets.UTF_8).size <= 255 && it.none { c -> c == '/' || c == '\\' || c.isISOControl() }
}

internal fun localDropEquals(secret: CharArray, supplied: String): Boolean {
    if (supplied.length != secret.size) return false
    var bits = 0
    secret.indices.forEach { bits = bits or (secret[it].code xor supplied[it].code) }
    return bits == 0
}

internal fun isLocalDropAddress(address: InetAddress): Boolean = address is Inet4Address &&
    !address.isLoopbackAddress && (address.isSiteLocalAddress || address.isLinkLocalAddress)

internal fun localDropSameSubnet(local: Inet4Address, peer: InetAddress, prefix: Int): Boolean {
    if (!isLocalDropAddress(peer) || prefix !in 8..32 || peer == local) return false
    fun bits(address: InetAddress) = java.nio.ByteBuffer.wrap(address.address).int
    return (bits(local) xor bits(peer)).ushr(32 - prefix) == 0
}

internal fun localDropPinMatches(pin: CharArray, value: String?): Boolean {
    if (value == null || !value.startsWith("Basic ") || value.length > 100) return false
    val expected = ByteArray(12)
    "telos:".toByteArray().copyInto(expected)
    pin.forEachIndexed { index, c -> expected[index + 6] = c.code.toByte() }
    val supplied = runCatching { Base64.getDecoder().decode(value.substring(6)) }.getOrNull()
    return try { supplied != null && MessageDigest.isEqual(expected, supplied) }
    finally { expected.fill(0); supplied?.fill(0) }
}
