package dev.mint.probe

import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

object Archive {
    private val header="MintLab1".toByteArray()
    private val random=SecureRandom()
    fun newKey()=ByteArray(32).also(random::nextBytes)
    fun seal(data:ByteArray,key:ByteArray):ByteArray{
        val nonce=ByteArray(12).also(random::nextBytes)
        return header+nonce+transform(Cipher.ENCRYPT_MODE,key,nonce,data)
    }
    fun open(blob:ByteArray,key:ByteArray):ByteArray{
        require(blob.size>=36 && blob.copyOf(8).contentEquals(header))
        return transform(Cipher.DECRYPT_MODE,key,blob.copyOfRange(8,20),blob.copyOfRange(20,blob.size))
    }
    private fun transform(mode:Int,key:ByteArray,nonce:ByteArray,input:ByteArray):ByteArray{
        require(key.size==32)
        return Cipher.getInstance("AES/GCM/NoPadding").run{
            init(mode,SecretKeySpec(key,"AES"),GCMParameterSpec(128,nonce))
            updateAAD(header)
            doFinal(input)
        }
    }
}
