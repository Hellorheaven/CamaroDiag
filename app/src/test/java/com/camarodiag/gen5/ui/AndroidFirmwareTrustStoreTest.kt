package com.camarodiag.gen5.ui

import org.junit.Assert.*
import org.junit.Test
import java.nio.file.Files
import java.security.KeyPairGenerator
import java.security.MessageDigest

class AndroidFirmwareTrustStoreTest {
    @Test fun privateIndependentTrustRejectsMissingAndTamperedRecords(){
        val root=Files.createTempDirectory("firmware-trust-test")
        try{
            val board="0102030405060708090a0b0c0d0e0f10"
            val store=AndroidFirmwareTrustStore.forTest(root)
            assertTrue(store.boards().isEmpty())
            assertTrue(runCatching{store.load(board)}.isFailure)
            val der=KeyPairGenerator.getInstance("RSA").apply{initialize(2048)}.generateKeyPair().public.encoded
            val pin=MessageDigest.getInstance("SHA-256").digest(der)
            Files.write(root.resolve("publisher.der"),der)
            Files.write(root.resolve("publisher.sha256"),pin)
            Files.write(root.resolve(board+".key"),ByteArray(32){7})
            assertEquals(listOf(board),store.boards())
            val trusted=store.load(board)
            assertArrayEquals(ByteArray(16){(it+1).toByte()},trusted.board)
            assertArrayEquals(pin,trusted.pin)
            assertEquals(2048,trusted.publisher.modulus.bitLength())
            assertTrue(trusted.credential.all{it==7.toByte()})
            trusted.close()
            assertTrue(trusted.credential.all{it==0.toByte()})
            Files.write(root.resolve("publisher.sha256"),ByteArray(32){9})
            assertTrue(runCatching{store.load(board)}.isFailure)
            Files.write(root.resolve("publisher.sha256"),pin)
            Files.write(root.resolve(board+".key"),ByteArray(33){7})
            assertTrue(runCatching{store.load(board)}.isFailure)
            Files.write(root.resolve(board+".key"),ByteArray(32))
            assertTrue(runCatching{store.load(board)}.isFailure)
            assertTrue(runCatching{store.load("../publisher")}.isFailure)
        }finally{root.toFile().deleteRecursively()}
    }
}
