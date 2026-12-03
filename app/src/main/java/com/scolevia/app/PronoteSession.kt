package com.scolevia.app

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import java.io.IOException
import java.io.File
import okhttp3.HttpUrl
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.math.BigInteger
import java.security.KeyFactory
import java.security.MessageDigest
import java.security.SecureRandom
import java.security.spec.RSAPublicKeySpec
import java.util.Base64
import java.util.Locale
import java.util.concurrent.TimeUnit
import java.util.zip.Deflater
import java.util.zip.Inflater
import java.util.zip.InflaterInputStream
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

// Protocol behavior adapted from PronotePy 2.15.7. See META-INF/PRONOTEPY-LICENSE.txt.
internal class PronoteSession(private val page: HttpUrl, private val role: Role) {
    lateinit var general: JSONObject
        private set
    lateinit var resources: List<JSONObject>
        private set
    private lateinit var attributes: Map<String, String>
    private val crypto = PronoteCrypto()
    private val client = Client.newBuilder().cookieJar(SessionCookies()).build()
    var browserId: String? = null
        private set
    private var sequence = 1
    private var tabs = emptySet<Int>()

    fun signIn(username: String, password: String, pin: String, device: String = "", mobile: Int = 0, priorBrowser: String? = null): JSONObject {
        val html = exchange(Request.Builder().url(page))
        val start = Regex("""Start\s*\(\{([^}]*)\}\)""").find(html)?.groupValues?.get(1)
            ?: throw ConnectionIssue("url")
        attributes = start.split(',').mapNotNull { item ->
            val pair = item.split(':', limit = 2)
            if (pair.size == 2) pair[0].trim().trim('\'', '"') to pair[1].trim().trim('\'', '"') else null
        }.toMap()
        val space = attributes.getValue("a").toInt()
        val seed = ByteArray(16).also(SecureRandom()::nextBytes)
        val uuid = if (flag("http")) rsa(seed) else seed
        val parameters = call("FonctionParametres", obj("Uuid" to Base64.getEncoder().encodeToString(uuid), "identifiantNav" to (priorBrowser ?: JSONObject.NULL)),
            newIv = digest("MD5", seed))
        general = parameters.getJSONObject("General")
        browserId = parameters.optString("identifiantNav").takeIf(String::isNotBlank)
        val identity = call("Identification", obj(
            "genreConnexion" to 0, "genreEspace" to space, "identifiant" to username,
            "pourENT" to false, "enConnexionAuto" to false, "demandeConnexionAuto" to false,
            "demandeConnexionAppliMobile" to (mobile == 1), "demandeConnexionAppliMobileJeton" to (mobile == 1),
            "enConnexionAppliMobile" to (mobile == 2), "uuidAppliMobile" to device, "loginTokenSAV" to "",
        ))
        val login = if (identity.optBoolean("modeCompLog")) username.lowercase(Locale.ROOT) else username
        val pass = if (identity.optBoolean("modeCompMdp")) password.lowercase(Locale.ROOT) else password
        val hashed = digest("SHA-256", (identity.optString("alea") + pass).toByteArray()).hex().uppercase(Locale.ROOT)
        val authCrypto = PronoteCrypto(crypto.iv, digest("MD5", (login + hashed).toByteArray()))
        val challenge = identity.optString("challenge").takeIf(String::isNotEmpty)
            ?: throw ConnectionIssue(if (mobile == 0) "credentials" else "expired")
        val auth = call("Authentification", obj(
            "connexion" to 0, "challenge" to authCrypto.encrypt(challenge.toByteArray()).hex(), "espace" to space,
        ))
        val key = auth.optString("cle").takeIf(String::isNotEmpty)
            ?: throw ConnectionIssue(if (mobile == 0) "credentials" else "expired")
        val data = try {
            authCrypto.decrypt(key.unhex()).decodeToString().split(',').map { it.toInt().toByte() }.toByteArray()
        } catch (_: Exception) {
            throw ConnectionIssue(if (mobile == 0) "credentials" else "expired")
        }
        crypto.key = digest("MD5", data)
        val actions = auth.optJSONObject("actionsDoubleAuth")?.optString("V").orEmpty()
        if (actions.isNotEmpty()) verifyDevice(JSONArray(actions), pin)
        val account = call("ParametresUtilisateur")
        val root = account.getJSONObject("ressource")
        tabs = availableTabs(account.opt("listeOnglets")).toSet()
        resources = when (role) {
            Role.Parent -> root.array("listeRessources").objects()
            Role.Student -> listOf(root)
        }
        if (resources.isEmpty()) throw ConnectionIssue("child")
        return auth
    }

    fun call(name: String, data: JSONObject? = null, tab: Int? = null, child: JSONObject? = null, newIv: ByteArray? = null): JSONObject {
        val payload = JSONObject()
        if (data != null) payload.put("data", data)
        if (tab != null) {
            if (tab !in tabs) throw ConnectionIssue("unavailable")
            val signature = obj("onglet" to tab)
            if (role == Role.Parent && child != null) {
                signature.put("membre", obj("N" to child.getString("N"), "G" to 4))
            }
            payload.put("Signature", signature)
        }
        val number = crypto.encrypt(sequence.toString().toByteArray()).hex()
        val encoded = encode(payload)
        val packet = obj("session" to attributes.getValue("h").toLong(), "no" to number, "id" to name, "dataSec" to encoded)
        val endpoint = page.newBuilder().query(null).removePathSegment(page.pathSegments.lastIndex)
            .addPathSegments("appelfonction/${attributes.getValue("a")}/${attributes.getValue("h")}/$number").build()
        val reply = JSONObject(exchange(Request.Builder().url(endpoint).post(packet.toString().toRequestBody(JsonMime))))
        sequence += 2
        reply.optJSONObject("Erreur")?.let {
            throw ConnectionIssue(when (it.optInt("G")) {
                10, 22 -> "expired"
                25 -> "rate"
                else -> if (name == "Authentification") "credentials" else "unavailable"
            })
        }
        if (newIv != null) crypto.iv = newIv
        val value = reply.opt("dataSec") ?: return JSONObject()
        val envelope = if (value is JSONObject) value else decode(value.toString())
        return envelope.optJSONObject("data") ?: JSONObject()
    }

    fun avatarKey(id: String): String = digest("SHA-256", "${page.scheme}://${page.host}:${page.port}/${page.pathSegments.dropLast(1)}/$id".toByteArray()).hex()

    fun photo(id: String): Bitmap? {
        val endpoint = attachmentUrl(id, "photo.jpg")
        return try {
            client.newCall(Request.Builder().url(endpoint).header("User-Agent", DesktopAgent).build()).execute().use { reply ->
                val body = reply.body ?: return null
                if (!reply.isSuccessful || body.source().request(512L * 1024 + 1)) return null
                val bytes = body.bytes()
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
                val edge = maxOf(bounds.outWidth, bounds.outHeight)
                if (edge !in 1..8192) return null
                val sample = Integer.highestOneBit((edge / 128).coerceAtLeast(1))
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
            }
        } catch (_: IOException) {
            null
        }
    }

    private fun attachmentUrl(id: String, filename: String): HttpUrl {
        val token = crypto.encrypt(obj("N" to id, "Actif" to true).toString().toByteArray()).hex()
        return page.newBuilder().query(null).removePathSegment(page.pathSegments.lastIndex)
            .addPathSegments("FichiersExternes/$token").addPathSegment(filename)
            .addQueryParameter("Session", attributes.getValue("h")).build()
    }

    fun homeworkLink(address: String): HttpUrl? = page.resolve(address.trim())?.takeIf {
        address.isNotBlank() && it.username.isEmpty() && it.password.isEmpty()
    }

    fun isSchoolUrl(url: HttpUrl): Boolean = url.scheme == page.scheme && url.host == page.host && url.port == page.port

    fun downloadHomework(resource: HomeworkResource, target: File) {
        val url = resource.id?.let { attachmentUrl(it, resource.name) }
            ?: resource.url?.let(::homeworkLink)?.takeIf(::isSchoolUrl)
            ?: throw ConnectionIssue("unavailable")
        client.newCall(Request.Builder().url(url).header("User-Agent", DesktopAgent).build()).execute().use { reply ->
            val body = reply.body ?: throw ConnectionIssue("unavailable")
            if (!reply.isSuccessful || body.contentType()?.subtype == "html") throw ConnectionIssue("unavailable")
            val limit = 50L * 1024 * 1024
            if (body.contentLength() > limit) throw ConnectionIssue("unavailable")
            body.byteStream().use { input ->
                target.outputStream().use { output ->
                    val buffer = ByteArray(32 * 1024)
                    var total = 0L
                    while (true) {
                        val read = input.read(buffer)
                        if (read < 0) break
                        total += read
                        if (total > limit) throw ConnectionIssue("unavailable")
                        output.write(buffer, 0, read)
                    }
                    if (total == 0L) throw ConnectionIssue("unavailable")
                }
            }
        }
    }

    private fun flag(name: String) = attributes[name]?.lowercase(Locale.ROOT) in setOf("true", "1")

    private fun encode(value: JSONObject): Any {
        val encrypted = flag("CrA")
        val compressed = flag("CoA")
        if (!encrypted && !compressed) return value
        var binary = value.toString().toByteArray()
        if (compressed) {
            val zip = Deflater(6, true)
            try {
                val output = java.io.ByteArrayOutputStream()
                java.util.zip.DeflaterOutputStream(output, zip).use { it.write(binary.hex().toByteArray()) }
                binary = output.toByteArray()
            } finally { zip.end() }
        }
        if (encrypted) binary = crypto.encrypt(binary)
        return binary.hex().uppercase(Locale.ROOT)
    }

    private fun decode(value: String): JSONObject {
        var binary = value.unhex()
        if (flag("CrA")) binary = crypto.decrypt(binary)
        if (flag("CoA")) {
            val inflater = Inflater(true)
            try {
                binary = InflaterInputStream(binary.inputStream(), inflater).use { it.readBytes() }
            } finally { inflater.end() }
        }
        return JSONObject(binary.decodeToString())
    }

    private fun verifyDevice(actions: JSONArray, pin: String) {
        val steps = (0 until actions.length()).map(actions::optInt)
        val registration = obj("action" to 3, "avecIdentification" to true, "strIdentification" to "Scolévia")
        if (3 in steps) {
            if (pin.isBlank()) throw ConnectionIssue("mfa")
            val code = crypto.encrypt(pin.toByteArray()).hex()
            if (!call("SecurisationCompteDoubleAuth", obj("action" to 0, "codePin" to code)).optBoolean("result")) {
                throw ConnectionIssue("mfa")
            }
            registration.put("codePin", code)
        }
        if (5 in steps || 3 in steps) call("SecurisationCompteDoubleAuth", registration)
    }

    private fun exchange(builder: Request.Builder): String =
        client.newCall(builder.header("User-Agent", if (page.pathSegments.last().startsWith("mobile.")) "iPhone" else DesktopAgent).build())
            .execute().use { reply ->
                if (reply.isRedirect) throw ConnectionIssue("redirect")
                if (reply.code == 429) throw ConnectionIssue("rate")
                if (!reply.isSuccessful) throw ConnectionIssue("unavailable")
                reply.body?.string() ?: throw ConnectionIssue("unavailable")
            }

    private fun rsa(bytes: ByteArray): ByteArray {
        val key = KeyFactory.getInstance("RSA").generatePublic(RSAPublicKeySpec(BigInteger(RsaModulus), BigInteger.valueOf(65537)))
        return Cipher.getInstance("RSA/ECB/PKCS1Padding").apply { init(Cipher.ENCRYPT_MODE, key) }.doFinal(bytes)
    }

    companion object {
        private val JsonMime = "application/json; charset=utf-8".toMediaType()
        private const val DesktopAgent = "Mozilla/5.0 (X11; Ubuntu; Linux x86_64; rv:73.0) Gecko/20100101 Firefox/73.0"
        private val Client = OkHttpClient.Builder().connectTimeout(8, TimeUnit.SECONDS).readTimeout(15, TimeUnit.SECONDS)
            .followRedirects(false).followSslRedirects(false).build()
        private const val RsaModulus = "130337874517286041778445012253514395801341480334668979416920989365464528904618150245388048105865059387076357492684573172203245221386376405947824377827224846860699130638566643129067735803555082190977267155957271492183684665050351182476506458843580431717209261903043895605014125081521285387341454154194253026277"
        private fun availableTabs(value: Any?): List<Int> = when (value) {
            is Number -> listOf(value.toInt())
            is JSONArray -> (0 until value.length()).flatMap { availableTabs(value.opt(it)) }
            is JSONObject -> value.keys().asSequence().flatMap { availableTabs(value.opt(it)).asSequence() }.toList()
            else -> emptyList()
        }
    }
}

private class SessionCookies : CookieJar {
    private val saved = mutableListOf<Cookie>()

    override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
        for (cookie in cookies) {
            saved.removeAll { it.name == cookie.name && it.domain == cookie.domain && it.path == cookie.path }
            if (cookie.expiresAt > System.currentTimeMillis()) saved.add(cookie)
        }
    }

    override fun loadForRequest(url: HttpUrl): List<Cookie> {
        saved.removeAll { it.expiresAt <= System.currentTimeMillis() }
        return saved.filter { it.matches(url) }
    }
}

internal class PronoteCrypto(var iv: ByteArray = ByteArray(16), var key: ByteArray = digest("MD5", byteArrayOf())) {
    fun encrypt(bytes: ByteArray) = cipher(Cipher.ENCRYPT_MODE).doFinal(bytes)
    fun decrypt(bytes: ByteArray) = cipher(Cipher.DECRYPT_MODE).doFinal(bytes)
    private fun cipher(mode: Int) = Cipher.getInstance("AES/CBC/PKCS5Padding").apply {
        init(mode, SecretKeySpec(key, "AES"), IvParameterSpec(this@PronoteCrypto.iv))
    }
}

internal fun obj(vararg pairs: Pair<String, Any>) = JSONObject().apply { pairs.forEach { (key, value) -> put(key, value) } }
internal fun digest(algorithm: String, bytes: ByteArray): ByteArray = MessageDigest.getInstance(algorithm).digest(bytes)
internal fun ByteArray.hex() = joinToString("") { "%02x".format(it) }
internal fun String.unhex(): ByteArray {
    require(length % 2 == 0)
    return ByteArray(length / 2) { substring(2 * it, 2 * it + 2).toInt(16).toByte() }
}
internal fun JSONArray.objects() = (0 until length()).mapNotNull(::optJSONObject)
internal fun JSONObject.array(key: String) = optJSONArray(key) ?: optJSONObject(key)?.optJSONArray("V") ?: JSONArray()
internal fun JSONObject.wrapped(key: String): JSONObject = optJSONObject(key)?.optJSONObject("V") ?: JSONObject()
internal fun JSONObject.value(key: String) = optJSONObject(key)?.optString("V").orEmpty()
