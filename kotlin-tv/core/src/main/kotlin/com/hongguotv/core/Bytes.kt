// SPDX-License-Identifier: GPL-3.0-only
package com.hongguotv.core

import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec
import org.bouncycastle.crypto.digests.SM3Digest

internal fun Byte.u() = toInt() and 255
internal fun hex(value: String): ByteArray {
    require(value.length % 2 == 0)
    return ByteArray(value.length / 2) { value.substring(it * 2, it * 2 + 2).toInt(16).toByte() }
}
internal fun ByteArray.hex() = joinToString("") { "%02x".format(it.u()) }
/**
 * Decodes base64, tolerating a missing padding and a url-safe alphabet.
 *
 * The basic decoder refuses a length that is not a multiple of four when the padding is
 * missing, and it refuses it with an IllegalArgumentException - an unchecked exception that
 * takes down whatever asked for the bytes. A key or a seed that arrives without its padding is
 * a normal thing to find, so the padding is added here and a body that is not base64 at all
 * becomes an IOException like every other bad input.
 */
internal fun decode64(s: String): ByteArray {
    val normalized=s.replace('-','+').replace('_','/')
    val padded=when(normalized.length%4) {
        0->normalized
        2->normalized+"=="
        3->normalized+"="
        else->throw IOException("Base64 长度无效")
    }
    return try { Base64.getDecoder().decode(padded) } catch(e: IllegalArgumentException) { throw IOException("Base64 解码失败",e) }
}
internal fun ByteArray.base64(): String = Base64.getEncoder().encodeToString(this)
internal fun le32(n: Int) = ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(n).array()
internal fun be32(n: Int) = ByteBuffer.allocate(4).putInt(n).array()
internal fun le64(n: Long) = ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN).putLong(n).array()
internal fun ByteArray.i32(at: Int, little: Boolean = false) = ByteBuffer.wrap(this, at, 4).order(if (little) ByteOrder.LITTLE_ENDIAN else ByteOrder.BIG_ENDIAN).int
internal fun ByteArray.u32(at: Int) = i32(at).toLong() and 0xffffffffL
internal fun ByteArray.i64(at: Int, little: Boolean = false) = ByteBuffer.wrap(this, at, 8).order(if (little) ByteOrder.LITTLE_ENDIAN else ByteOrder.BIG_ENDIAN).long
internal fun digest(algorithm: String, value: ByteArray): ByteArray = MessageDigest.getInstance(algorithm).digest(value)
internal fun sm3(value: ByteArray): ByteArray = SM3Digest().let { d -> d.update(value, 0, value.size); ByteArray(32).also { d.doFinal(it, 0) } }
internal fun aes(mode: String, key: ByteArray, iv: ByteArray, data: ByteArray): ByteArray = Cipher.getInstance("AES/$mode/NoPadding").run {
    init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), IvParameterSpec(iv)); doFinal(data)
}
/**
 * One AES-CTR decryptor reused across the many samples of a single read.
 *
 * An episode is stored as a few dozen encrypted samples inside one 512 KiB chunk, and
 * [aes] builds a fresh [Cipher] for every one of them. `Cipher.getInstance` walks the
 * provider list and instantiates a new engine each time - measured on the TV this is the
 * dominant cost of a chunk, far above the AES rounds themselves, because the box's CPU is
 * slow enough that the fixed cost is no longer noise.
 *
 * A [Cipher] keeps its algorithm after `init`, so one instance can serve every sample: only
 * the IV changes, and `init` is far cheaper than `getInstance`. Instances are not thread
 * safe, so this is owned by the single loader thread that calls [RemoteVideo.read].
 */
internal class AesCtrSession {
    private val cipher=Cipher.getInstance("AES/CTR/NoPadding")
    private var spec: SecretKeySpec?=null
    private var keyBytes: ByteArray?=null
    fun decrypt(key: ByteArray,iv: ByteArray,data: ByteArray): ByteArray {
        val cached=spec
        val use=if(cached!=null && keyBytes.contentEquals(key)) cached else SecretKeySpec(key,"AES").also { spec=it; keyBytes=key.copyOf() }
        cipher.init(Cipher.DECRYPT_MODE,use,IvParameterSpec(iv))
        return cipher.doFinal(data)
    }
}
internal fun xor(a: ByteArray, b: ByteArray) = ByteArray(a.size) { (a[it].u() xor b[it % b.size].u()).toByte() }
internal fun rol(v: Int, n: Int) = Integer.rotateLeft(v, n)
internal fun ror(v: Int, n: Int) = Integer.rotateRight(v, n)
