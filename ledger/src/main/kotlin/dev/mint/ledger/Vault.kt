package dev.mint.ledger

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

interface Repository {
    fun read():Book
    fun saveDraft(expected:Long,draft:Form)
    fun commit(expected:Long,next:Book):Book
}
object Vault {
    private val format=Json { encodeDefaults=true }
    private val signature="MINTBD01".toByteArray()
    private val random=SecureRandom()
    const val limit=32*1024*1024
    fun draftBytes(form:Form)=format.encodeToString(form).toByteArray().also{require(it.size<256*1024)}
    fun draft(bytes:ByteArray)=format.decodeFromString<Form>(bytes.decodeToString(throwOnInvalidSequence=true))
    fun encode(book:Book)=format.encodeToString(book).toByteArray()
    fun decode(bytes:ByteArray)=format.decodeFromString<Book>(bytes.decodeToString(throwOnInvalidSequence=true)).verified()
    private fun cipher(mode:Int,password:CharArray,header:ByteArray):Cipher{
        require(password.size>=10){"Use at least 10 characters"}
        val spec=PBEKeySpec(password,header.copyOfRange(8,24),600000,256)
        val key=try{SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded}finally{spec.clearPassword()}
        return try{
            Cipher.getInstance("AES/GCM/NoPadding").apply{
                init(mode,SecretKeySpec(key,"AES"),GCMParameterSpec(128,header.copyOfRange(24,36)))
                updateAAD(header)
            }
        }finally{key.fill(0)}
    }
    fun export(book:Book,password:CharArray):ByteArray{
        val header=signature+ByteArray(28).also(random::nextBytes)
        val bytes=encode(book.verified())
        require(bytes.size<=limit-52){"Backup exceeds the 32 MiB limit"}
        return try{header+cipher(Cipher.ENCRYPT_MODE,password,header).doFinal(bytes)}finally{bytes.fill(0)}
    }
    fun inspect(bytes:ByteArray,password:CharArray):Book{
        require(bytes.size in 52..limit && bytes.copyOf(8).contentEquals(signature)){"Invalid backup format"}
        val plain=cipher(Cipher.DECRYPT_MODE,password,bytes.copyOf(36)).doFinal(bytes,36,bytes.size-36)
        return try{decode(plain)}finally{plain.fill(0)}
    }
}
