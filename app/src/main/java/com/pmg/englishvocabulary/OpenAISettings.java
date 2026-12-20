package com.pmg.englishvocabulary;

import android.content.Context;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.AtomicFile;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyStore;
import java.util.Arrays;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

final class OpenAISettings {
    private static final String ALIAS = "openai-settings-v1";
    private final AtomicFile file;

    OpenAISettings(Context context) {
        file = new AtomicFile(new File(context.getNoBackupFilesDir(), ALIAS));
    }

    private SecretKey key(boolean create) throws GeneralSecurityException, IOException {
        KeyStore store = KeyStore.getInstance("AndroidKeyStore");
        store.load(null);
        SecretKey existing = (SecretKey) store.getKey(ALIAS, null);
        if (existing != null) return existing;
        if (!create) throw new GeneralSecurityException();
        KeyGenerator generator = KeyGenerator.getInstance("AES", "AndroidKeyStore");
        generator.init(new KeyGenParameterSpec.Builder(ALIAS,
                KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256).build());
        return generator.generateKey();
    }

    void save(String model, String token) throws IOException, GeneralSecurityException {
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.ENCRYPT_MODE, key(true));
        byte[] encrypted = cipher.doFinal((model + "\n" + token).getBytes(StandardCharsets.UTF_8));
        FileOutputStream out = file.startWrite();
        try {
            out.write(cipher.getIV().length);
            out.write(cipher.getIV());
            out.write(encrypted);
            file.finishWrite(out);
        } catch (IOException e) {
            file.failWrite(out);
            throw e;
        }
    }

    String[] read() throws IOException, GeneralSecurityException {
        if (!file.getBaseFile().exists()) return null;
        byte[] data = file.readFully();
        if (data.length < 2) throw new IOException();
        int offset = 1 + (data[0] & 255);
        if (offset >= data.length) throw new IOException();
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.DECRYPT_MODE, key(false),
                new GCMParameterSpec(128, Arrays.copyOfRange(data, 1, offset)));
        String text = new String(cipher.doFinal(data, offset, data.length - offset), StandardCharsets.UTF_8);
        return text.split("\n", 2);
    }

    void clear() throws IOException, GeneralSecurityException {
        KeyStore store = KeyStore.getInstance("AndroidKeyStore");
        store.load(null);
        store.deleteEntry(ALIAS);
        file.delete();
    }
}
