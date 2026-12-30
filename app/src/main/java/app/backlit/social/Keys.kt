package app.backlit.social

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.math.BigInteger
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.MessageDigest
import java.security.PrivateKey
import java.security.SecureRandom
import java.security.Signature
import java.security.interfaces.ECPublicKey
import java.security.spec.ECGenParameterSpec
import java.security.spec.PKCS8EncodedKeySpec
import java.security.spec.X509EncodedKeySpec
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** A key that proves a sign-in belongs to this phone. A stolen token is worth nothing without it. */
class SigningKey(private val secret: PrivateKey, private val open: ECPublicKey) {
    private val x get() = open.w.affineX.fixed()
    private val y get() = open.w.affineY.fixed()

    val jwk: JsonObject get() = buildJsonObject { put("kty", "EC"); put("crv", "P-256"); put("x", x.url64()); put("y", y.url64()) }

    /** The key as a name others can check a signature against. */
    val did: String get() = "did:key:z" + base58(byteArrayOf(0x80.toByte(), 0x24, (2 + (y.last().toInt() and 1)).toByte()) + x)

    /** The two halves of the signature side by side, as the web wants them. */
    fun sign(data: ByteArray): ByteArray = plain(Signature.getInstance("SHA256withECDSA").run { initSign(secret); update(data); sign() })

    fun token(head: JsonObject, claims: JsonObject): String {
        val words = head.toString().toByteArray().url64() + "." + claims.toString().toByteArray().url64()
        return words + "." + sign(words.toByteArray()).url64()
    }

    companion object {
        private const val STORE = "AndroidKeyStore"
        private const val SOFT = "soft:"

        fun fresh(): SigningKey = KeyPairGenerator.getInstance("EC").run { initialize(ECGenParameterSpec("secp256r1")); generateKeyPair() }.let { SigningKey(it.private, it.public as ECPublicKey) }

        /** A new key and the text that finds it again. It stays inside the phone's key store, where there is one that works. */
        fun kept(): Pair<String, SigningKey> {
            val name = "bluesky-" + randomText(9)
            try {
                val made = KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_EC, STORE).run {
                    initialize(KeyGenParameterSpec.Builder(name, KeyProperties.PURPOSE_SIGN).setAlgorithmParameterSpec(ECGenParameterSpec("secp256r1")).setDigests(KeyProperties.DIGEST_SHA256).build())
                    generateKeyPair()
                }
                val key = SigningKey(made.private, made.public as ECPublicKey)
                key.sign(ByteArray(1))
                return name to key
            } catch (e: Exception) {
                // Some phones have a broken key store, and the tests have none.
                val pair = KeyPairGenerator.getInstance("EC").run { initialize(ECGenParameterSpec("secp256r1")); generateKeyPair() }
                return SOFT + pair.private.encoded.url64() + "." + pair.public.encoded.url64() to SigningKey(pair.private, pair.public as ECPublicKey)
            }
        }

        fun find(name: String): SigningKey? = try {
            if (name.startsWith(SOFT)) {
                val (secret, open) = name.removePrefix(SOFT).split(".").map { Base64.decode(it, WEB) }
                KeyFactory.getInstance("EC").run { SigningKey(generatePrivate(PKCS8EncodedKeySpec(secret)), generatePublic(X509EncodedKeySpec(open)) as ECPublicKey) }
            } else KeyStore.getInstance(STORE).apply { load(null) }.let { store -> SigningKey(store.getKey(name, null) as PrivateKey, store.getCertificate(name).publicKey as ECPublicKey) }
        } catch (e: Exception) { null }

        fun drop(name: String) { if (!name.startsWith(SOFT)) runCatching { KeyStore.getInstance(STORE).apply { load(null) }.deleteEntry(name) } }
    }
}

/** The proof that goes with every request. [nonce] is the server's last word, and [token] what the proof belongs to. */
internal fun SigningKey.proof(method: String, url: String, nonce: String?, token: String? = null, now: Long = System.currentTimeMillis()): String = token(
    JsonObject(mapOf("typ" to JsonPrimitive("dpop+jwt"), "alg" to JsonPrimitive("ES256"), "jwk" to jwk)),
    buildJsonObject {
        put("jti", randomText(16)); put("htm", method); put("htu", url.substringBefore("?")); put("iat", now / 1000)
        if (nonce != null) put("nonce", nonce)
        if (token != null) put("ath", sha256(token.toByteArray()).url64())
    },
)

private const val WEB = Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP

internal fun ByteArray.url64(): String = Base64.encodeToString(this, WEB)
internal fun sha256(data: ByteArray): ByteArray = MessageDigest.getInstance("SHA-256").digest(data)
internal fun randomText(bytes: Int): String = ByteArray(bytes).also { SecureRandom().nextBytes(it) }.url64()

private fun BigInteger.fixed(): ByteArray = toByteArray().let { if (it.size > 32) it.copyOfRange(it.size - 32, it.size) else ByteArray(32 - it.size) + it }

/** Java wraps the two numbers of a signature. This takes them out. */
internal fun plain(wrapped: ByteArray): ByteArray {
    var at = if (wrapped[1].toInt() and 0x80 != 0) 3 else 2
    fun next(): ByteArray {
        val size = wrapped[at + 1].toInt()
        val number = BigInteger(wrapped.copyOfRange(at + 2, at + 2 + size))
        at += 2 + size
        return number.fixed()
    }
    return next() + next()
}

private const val DIGITS = "123456789ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz"

internal fun base58(data: ByteArray): String {
    var number = BigInteger(1, data)
    val out = StringBuilder()
    val base = BigInteger.valueOf(58)
    while (number.signum() > 0) { val (rest, digit) = number.divideAndRemainder(base); out.append(DIGITS[digit.toInt()]); number = rest }
    data.takeWhile { it.toInt() == 0 }.forEach { _ -> out.append('1') }
    return out.reverse().toString()
}
