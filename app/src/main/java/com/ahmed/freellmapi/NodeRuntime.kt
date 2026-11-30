package com.ahmed.freellmapi

import android.content.Context
import java.io.File
import java.io.FileOutputStream
import java.security.SecureRandom
import java.util.zip.ZipInputStream

/**
 * Owns everything about running the bundled Node.js runtime on-device:
 *
 *  - The Node binary itself ships in jniLibs as `libnodebin.so`, so Android
 *    extracts it into [Context.getApplicationInfo.nativeLibraryDir] — the one
 *    location an app may still execve() from under Android 10+ W^X rules.
 *    Its Termux dependency libraries keep their real sonames. The plain
 *    `.so` ones (libc++_shared.so, libcares.so, libsqlite3.so) ship in
 *    jniLibs beside the binary; the VERSIONED ones (libcrypto.so.3,
 *    libssl.so.3, libicu*.so.79, libz.so.1) cannot — AGP's mergeNativeLibs
 *    silently drops jniLibs files not ending in exactly ".so" — so they
 *    ship as `assets/native-libs/arm64-v8a/` and [ensureNativeLibs]
 *    extracts them into app-private storage. LD_LIBRARY_PATH covers both
 *    directories, and the linker looks the libs up by their exact sonames.
 *  - The upstream server+client payload ships as `assets/payload.zip`
 *    (built, unmodified upstream v0.16.55) and is extracted once into
 *    app-private storage; data (SQLite DB, logs, encryption key) lives in
 *    app-private storage too and survives payload upgrades.
 */
object NodeRuntime {

    /** Bump when the bundled payload or runtime changes shape. */
    const val PAYLOAD_VERSION = "0.16.55-3"

    private const val KEY_FILE = "encryption-key.txt"

    fun nodeBinary(context: Context): File =
        File(context.applicationInfo.nativeLibraryDir, "libnodebin.so")

    fun nativeLibDir(context: Context): File =
        File(context.applicationInfo.nativeLibraryDir)

    /** Where the versioned-soname dependency libs are extracted to. */
    fun bundledLibsDir(context: Context): File =
        File(context.filesDir, "native-libs").apply { mkdirs() }

    /** The extracted CA root bundle the Node process verifies TLS with. */
    fun caCertFile(context: Context): File =
        File(File(context.filesDir, "certs").apply { mkdirs() }, "cert.pem")

    /**
     * Extracts the files under assets/native-libs/arm64-v8a (the versioned-soname libs
     * AGP cannot ship via jniLibs) into app-private storage, once per
     * [PAYLOAD_VERSION]. The files only need to be readable by the linker;
     * they are loaded, never execve()'d, so private storage is fine.
     * Also extracts the CA root bundle (assets/certs/cert.pem): Termux
     * Node's TLS store lives at its own prefix path, which does not exist
     * inside the app — without this, every provider call failed on-device
     * with UNABLE_TO_GET_ISSUER_CERT_LOCALLY (v1.0.0 field report).
     */
    @Synchronized
    fun ensureNativeLibs(context: Context) {
        val target = bundledLibsDir(context)
        val marker = File(target, ".runtime-version")
        if (marker.exists() && marker.readText().trim() == PAYLOAD_VERSION &&
            File(target, "libssl.so.3").exists() && File(target, "libicudata.so.79").exists() &&
            caCertFile(context).exists()
        ) {
            return
        }
        val names = context.assets.list("native-libs/arm64-v8a") ?: emptyArray()
        require(names.isNotEmpty()) { "Bundled native libs missing from assets" }
        for (name in names) {
            val out = File(target, name)
            context.assets.open("native-libs/arm64-v8a/$name").use { input ->
                FileOutputStream(out).use { input.copyTo(it) }
            }
            out.setReadable(true, false)
            out.setExecutable(true, false)
        }
        context.assets.open("certs/cert.pem").use { input ->
            FileOutputStream(caCertFile(context)).use { input.copyTo(it) }
        }
        marker.writeText(PAYLOAD_VERSION)
    }

    fun appDir(context: Context): File = File(context.filesDir, "app")

    fun dataDir(context: Context): File = File(context.filesDir, "data").apply { mkdirs() }

    fun logFile(context: Context): File =
        File(context.filesDir, "logs").apply { mkdirs() }.let { File(it, "server.log") }

    /** Extracts assets/payload.zip into filesDir/app when the version changes. */
    @Synchronized
    fun ensurePayload(context: Context) {
        val target = appDir(context)
        val marker = File(target, ".payload-version")
        if (marker.exists() && marker.readText().trim() == PAYLOAD_VERSION &&
            File(target, "server/dist/index.js").exists()
        ) {
            return
        }
        // Clean re-extract: the payload is read-only program data.
        target.deleteRecursively()
        target.mkdirs()
        context.assets.open("payload.zip").use { input ->
            ZipInputStream(input.buffered()).use { zip ->
                var entry = zip.nextEntry
                while (entry != null) {
                    val out = File(target, entry.name)
                    // Zip-slip guard: never write outside the target dir.
                    require(out.canonicalPath.startsWith(target.canonicalPath + File.separator)) {
                        "Bad payload entry: ${entry.name}"
                    }
                    if (entry.isDirectory) {
                        out.mkdirs()
                    } else {
                        out.parentFile?.mkdirs()
                        FileOutputStream(out).use { zip.copyTo(it) }
                    }
                    zip.closeEntry()
                    entry = zip.nextEntry
                }
            }
        }
        marker.writeText(PAYLOAD_VERSION)
    }

    /**
     * The upstream server requires a 64-hex-char ENCRYPTION_KEY in production.
     * Generate one on first run and persist it in app-private storage so the
     * encrypted provider keys in the DB stay decryptable across restarts.
     */
    @Synchronized
    fun encryptionKey(context: Context): String {
        val file = File(context.filesDir, KEY_FILE)
        if (file.exists()) {
            val existing = file.readText().trim()
            if (existing.matches(Regex("[0-9a-f]{64}"))) return existing
        }
        val bytes = ByteArray(32)
        SecureRandom().nextBytes(bytes)
        val hex = bytes.joinToString("") { "%02x".format(it) }
        file.writeText(hex)
        return hex
    }

    /** Full environment for the Node process. */
    fun serverEnv(context: Context): Map<String, String> {
        val app = appDir(context)
        val data = dataDir(context)
        val tmp = File(context.cacheDir, "tmp").apply { mkdirs() }
        return mapOf(
            // Termux Node's RUNPATH points at the (nonexistent) Termux prefix;
            // LD_LIBRARY_PATH is searched first by the Android linker and
            // redirects every bundled dependency: plain .so libs live in
            // nativeLibraryDir, versioned-soname libs in bundledLibsDir.
            "LD_LIBRARY_PATH" to nativeLibDir(context).absolutePath +
                ":" + bundledLibsDir(context).absolutePath,
            "PORT" to "3001",
            "HOST" to "127.0.0.1",
            "NODE_ENV" to "production",
            "ENCRYPTION_KEY" to encryptionKey(context),
            "FREEAPI_DB_PATH" to File(data, "freeapi.db").absolutePath,
            "CLIENT_DIST" to File(app, "client/dist").absolutePath,
            "HOME" to context.filesDir.absolutePath,
            "TMPDIR" to tmp.absolutePath,
            // The server's .env lookup would otherwise land inside the payload
            // dir; point it at a nonexistent path in private storage (dotenv
            // no-ops on a missing file) so env vars above are the only config.
            "FREEAPI_ENV_PATH" to File(data, "no-such.env").absolutePath,
            // OpenSSL (Termux build) looks for its config/modules under the
            // Termux prefix; keep it away from there — defaults are fine.
            "OPENSSL_CONF" to "/dev/null",
            // TLS trust store: point Node and OpenSSL at the extracted CA
            // root bundle. Without these, the Termux prefix store path is
            // missing on-device and every HTTPS provider call fails with
            // UNABLE_TO_GET_ISSUER_CERT_LOCALLY.
            "NODE_EXTRA_CA_CERTS" to caCertFile(context).absolutePath,
            "SSL_CERT_FILE" to caCertFile(context).absolutePath,
        )
    }
}
