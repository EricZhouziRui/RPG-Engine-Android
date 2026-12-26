package com.rpgengine.app.util

interface ApiKeyCipher {
    fun encrypt(plainText: String): String
    fun decrypt(cipherText: String): String
}

class AndroidKeystoreApiKeyCipher : ApiKeyCipher {
    override fun encrypt(plainText: String): String {
        error("Android Keystore encryption is not initialized yet.")
    }

    override fun decrypt(cipherText: String): String {
        error("Android Keystore decryption is not initialized yet.")
    }
}
