package io.github.badr375.novatv;

import android.content.Context;
import android.content.SharedPreferences;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;

import java.nio.charset.StandardCharsets;
import java.security.KeyStore;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/**
 * The Movie Database credential, kept only on this TV: encrypted with AES-GCM under a key that never leaves the
 * Android Keystore, in a preferences file of its own. The app has backups turned off, and nothing here is logged.
 */
final class SecretStore {
    private static final String KEY_ALIAS = "novatv.tmdb";
    private static final String PREFS = "nova_secret";
    private static final String K_IV = "tmdb.iv";
    private static final String K_DATA = "tmdb.data";

    private final SharedPreferences prefs;

    SecretStore(Context c) {
        prefs = c.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    boolean has() {
        return prefs.contains(K_DATA);
    }

    void put(String secret) {
        try {
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, key());
            byte[] data = cipher.doFinal(secret.getBytes(StandardCharsets.UTF_8));
            prefs.edit()
                    .putString(K_IV, Base64.encodeToString(cipher.getIV(), Base64.NO_WRAP))
                    .putString(K_DATA, Base64.encodeToString(data, Base64.NO_WRAP))
                    .apply();
        } catch (Exception e) {
            // Without a working Keystore the credential is not kept at all, rather than kept in the clear.
            clear();
        }
    }

    String get() {
        String iv = prefs.getString(K_IV, null), data = prefs.getString(K_DATA, null);
        if (iv == null || data == null) return null;
        try {
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, key(), new GCMParameterSpec(128, Base64.decode(iv, Base64.NO_WRAP)));
            return new String(cipher.doFinal(Base64.decode(data, Base64.NO_WRAP)), StandardCharsets.UTF_8);
        } catch (Exception e) {
            return null;
        }
    }

    void clear() {
        prefs.edit().clear().apply();
    }

    private static SecretKey key() throws Exception {
        KeyStore ks = KeyStore.getInstance("AndroidKeyStore");
        ks.load(null);
        KeyStore.Entry e = ks.getEntry(KEY_ALIAS, null);
        if (e instanceof KeyStore.SecretKeyEntry) return ((KeyStore.SecretKeyEntry) e).getSecretKey();
        KeyGenerator g = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore");
        g.init(new KeyGenParameterSpec.Builder(KEY_ALIAS, KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build());
        return g.generateKey();
    }
}
