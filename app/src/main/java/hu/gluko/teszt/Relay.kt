package hu.gluko.teszt

import android.content.Context
import android.util.Base64
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * The small shared server used for following: a Firebase Realtime Database reached over its REST API.
 *
 * Everything stored there is encrypted on the patient's phone (AES-256-GCM); the key only travels
 * inside the QR code, so the server (and whoever runs it) sees nothing but noise.
 *
 * Layout: /s/{channel}/owner      anonymous user id of the patient's phone (only it may write)
 *         /s/{channel}/v/{minute} one encrypted value per minute, kept for 24 hours
 *         /s/{channel}/e          encrypted diary entries of the last 48 hours
 *         /s/{channel}/last       encrypted latest batch (what followers listen to)
 */
object Relay {
    // Filled in once the Firebase project exists (Project settings → General / Realtime Database).
    const val DATABASE_URL = "https://gluko-6edc7-default-rtdb.europe-west1.firebasedatabase.app"   // e.g. https://gluko-xxxxx-default-rtdb.europe-west1.firebasedatabase.app
    const val API_KEY = "AIzaSyDvVPyKq7c3YstnRY4haPHxut2DEd-p08o"        // the "Web API key"

    val configured: Boolean get() = DATABASE_URL.isNotBlank() && API_KEY.isNotBlank()

    private val random = SecureRandom()

    // ---------------- ids and keys ----------------

    fun randomId(bytes: Int): String {
        val b = ByteArray(bytes)
        random.nextBytes(b)
        return Base64.encodeToString(b, Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP)
    }

    fun newChannel(): String = randomId(16)
    fun newKey(): String = randomId(32)

    fun encrypt(keyB64: String, plain: String): String {
        val key = Base64.decode(keyB64, Base64.URL_SAFE)
        val iv = ByteArray(12).also { random.nextBytes(it) }
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, iv))
        val out = iv + c.doFinal(plain.toByteArray(Charsets.UTF_8))
        return Base64.encodeToString(out, Base64.NO_WRAP)
    }

    fun decrypt(keyB64: String, data: String): String? = try {
        val key = Base64.decode(keyB64, Base64.URL_SAFE)
        val raw = Base64.decode(data, Base64.NO_WRAP)
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, raw, 0, 12))
        String(c.doFinal(raw, 12, raw.size - 12), Charsets.UTF_8)
    } catch (_: Exception) {
        null
    }

    // ---------------- anonymous sign-in ----------------

    private var idToken: String? = null
    private var tokenUntil = 0L

    /** User id of this phone on the server (created once, kept in the preferences). */
    fun uid(context: Context): String? {
        token(context) ?: return null
        return prefs(context).getString("uid", null)
    }

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences("relay", Context.MODE_PRIVATE)

    /** A valid sign-in token, renewed about every hour. Null without network. */
    @Synchronized
    fun token(context: Context): String? {
        if (!configured) return null
        val now = System.currentTimeMillis()
        idToken?.let { if (now < tokenUntil) return it }
        val p = prefs(context)
        val refresh = p.getString("refresh", null)
        try {
            val res = if (refresh == null) {
                val (code, body) = http("POST", "https://identitytoolkit.googleapis.com/v1/accounts:signUp?key=$API_KEY",
                    JSONObject().put("returnSecureToken", true).toString())
                if (code !in 200..299) { AppLog.i("Követés: bejelentkezés sikertelen ($code) ${body.take(160)}"); return null }
                val o = JSONObject(body)
                p.edit().putString("refresh", o.getString("refreshToken")).putString("uid", o.getString("localId")).apply()
                o.getString("idToken") to o.optString("expiresIn", "3600")
            } else {
                val form = "grant_type=refresh_token&refresh_token=" + URLEncoder.encode(refresh, "UTF-8")
                val (code, body) = http("POST", "https://securetoken.googleapis.com/v1/token?key=$API_KEY", form,
                    "application/x-www-form-urlencoded")
                if (code == 400) { p.edit().remove("refresh").apply(); AppLog.i("Követés: új bejelentkezés kell") ; return null }
                if (code !in 200..299) { AppLog.i("Követés: token frissítése sikertelen ($code)"); return null }
                val o = JSONObject(body)
                p.edit().putString("refresh", o.getString("refresh_token")).putString("uid", o.getString("user_id")).apply()
                o.getString("id_token") to o.optString("expires_in", "3600")
            }
            idToken = res.first
            tokenUntil = now + ((res.second.toLongOrNull() ?: 3600L) - 300L) * 1000L
            return idToken
        } catch (e: Exception) {
            AppLog.i("Követés: nincs hálózat (${e.javaClass.simpleName})")
            return null
        }
    }

    /** Forget the current token (after the server refused it). */
    @Synchronized
    fun dropToken() { idToken = null; tokenUntil = 0L }

    // ---------------- database ----------------

    fun url(path: String, token: String, query: String = ""): String =
        "$DATABASE_URL/$path.json?auth=$token" + (if (query.isNotEmpty()) "&$query" else "")

    /** One request to the database. Returns (HTTP code, body), code -1 without network. */
    fun db(context: Context, method: String, path: String, body: String? = null, query: String = ""): Pair<Int, String> {
        val t = token(context) ?: return -1 to "no token"
        val r = http(method, url(path, t, query), body)
        if (r.first == 401) dropToken()
        return r
    }

    fun http(method: String, url: String, body: String? = null, type: String = "application/json"): Pair<Int, String> = try {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 15_000
        c.readTimeout = 20_000
        if (method == "PATCH") {
            // HttpURLConnection has no PATCH; Firebase accepts the override header.
            c.requestMethod = "POST"
            c.setRequestProperty("X-HTTP-Method-Override", "PATCH")
        } else c.requestMethod = method
        if (body != null) {
            c.doOutput = true
            c.setRequestProperty("Content-Type", "$type; charset=utf-8")
            c.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
        }
        val code = c.responseCode
        val text = (if (code in 200..299) c.inputStream else c.errorStream)?.bufferedReader()?.use { it.readText() } ?: ""
        c.disconnect()
        code to text
    } catch (e: Exception) {
        -1 to (e.message ?: e.javaClass.simpleName)
    }

    /**
     * Listen to [path] with server-sent events until [stop] returns true or the connection breaks.
     * [onEvent] gets the event name ("put", "patch", "auth_revoked", …) and its data.
     * Returns the HTTP code of the attempt (200 when it ran and then ended).
     */
    fun stream(context: Context, path: String, stop: () -> Boolean, onConnection: (HttpURLConnection) -> Unit,
               onEvent: (String, String) -> Unit): Int {
        val t = token(context) ?: return -1
        val c = URL(url(path, t)).openConnection() as HttpURLConnection
        try {
            c.connectTimeout = 15_000
            c.readTimeout = 90_000 // the server sends keep-alive about every 30 seconds
            c.setRequestProperty("Accept", "text/event-stream")
            c.instanceFollowRedirects = true
            val code = c.responseCode
            if (code != 200) { if (code == 401) dropToken(); return code }
            onConnection(c)
            val reader = BufferedReader(InputStreamReader(c.inputStream, Charsets.UTF_8))
            var event = ""
            while (!stop()) {
                val line = reader.readLine() ?: break
                when {
                    line.startsWith("event:") -> event = line.substring(6).trim()
                    line.startsWith("data:") -> {
                        onEvent(event, line.substring(5).trim())
                        if (event == "auth_revoked" || event == "cancel") { dropToken(); break }
                    }
                }
            }
            return 200
        } catch (e: Exception) {
            return -1
        } finally {
            try { c.disconnect() } catch (_: Exception) {}
        }
    }
}
