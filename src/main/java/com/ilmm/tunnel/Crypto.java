package com.ilmm.tunnel;

import javax.crypto.BadPaddingException;
import javax.crypto.Cipher;
import javax.crypto.IllegalBlockSizeException;
import javax.crypto.NoSuchPaddingException;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.ByteBuffer;
import java.security.InvalidAlgorithmParameterException;
import java.security.InvalidKeyException;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Arrays;

public class Crypto {
    private static final int NONCE_LEN = 12;
    private static final int TAG_LEN = 16;
    private static final int AUTH_NONCE_LEN = 16;
    private static final int AUTH_TS_LEN = 8;

    private final SecretKeySpec key;
    private final SecureRandom random = new SecureRandom();

    public Crypto(String keyStr) {
        key = new SecretKeySpec(Arrays.copyOf(keyStr.getBytes(), 16), "AES");
    }

    public byte[] encrypt(byte[] data) throws CryptoException {
        try {
            byte[] nonce = new byte[NONCE_LEN];
            random.nextBytes(nonce);
            Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.ENCRYPT_MODE, key, new GCMParameterSpec(TAG_LEN * 8, nonce));
            byte[] enc = c.doFinal(data);
            byte[] out = new byte[nonce.length + enc.length];
            System.arraycopy(nonce, 0, out, 0, nonce.length);
            System.arraycopy(enc, 0, out, nonce.length, enc.length);
            return out;
        } catch (NoSuchPaddingException | NoSuchAlgorithmException | IllegalBlockSizeException
                 | BadPaddingException | InvalidAlgorithmParameterException | InvalidKeyException e) {
            throw new CryptoException(e.getMessage(), e);
        }
    }

    public byte[] decrypt(byte[] data) throws CryptoException {
        try {
            Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(TAG_LEN * 8, Arrays.copyOfRange(data, 0, NONCE_LEN)));
            return c.doFinal(Arrays.copyOfRange(data, NONCE_LEN, data.length));
        } catch (NoSuchPaddingException | NoSuchAlgorithmException | IllegalBlockSizeException
                 | BadPaddingException | InvalidAlgorithmParameterException | InvalidKeyException e) {
            throw new CryptoException(e.getMessage(), e);
        }
    }

    public byte[] makeAuthToken() throws Exception {
        byte[] gcmNonce = new byte[NONCE_LEN];
        byte[] authNonce = new byte[AUTH_NONCE_LEN];
        random.nextBytes(gcmNonce);
        random.nextBytes(authNonce);
        ByteBuffer plain = ByteBuffer.allocate(AUTH_TS_LEN + AUTH_NONCE_LEN)
                .putLong(System.currentTimeMillis()).put(authNonce);

        Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
        c.init(Cipher.ENCRYPT_MODE, key, new GCMParameterSpec(TAG_LEN * 8, gcmNonce));
        byte[] ct = c.doFinal(plain.array());
        byte[] token = new byte[NONCE_LEN + ct.length];
        System.arraycopy(gcmNonce, 0, token, 0, NONCE_LEN);
        System.arraycopy(ct, 0, token, NONCE_LEN, ct.length);
        return token;
    }

    public byte[] verifyAuthToken(byte[] token) throws Exception {
        byte[] gcmNonce = Arrays.copyOfRange(token, 0, NONCE_LEN);
        byte[] ct = Arrays.copyOfRange(token, NONCE_LEN, token.length);
        Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
        c.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(TAG_LEN * 8, gcmNonce));
        byte[] plain = c.doFinal(ct);
        long ts = ByteBuffer.wrap(plain, 0, AUTH_TS_LEN).getLong();

        if (Math.abs(System.currentTimeMillis() - ts) > 30_000) {
            throw new SecurityException("Auth token timestamp out of window");
        }

        return Arrays.copyOfRange(plain, AUTH_TS_LEN, plain.length);
    }
}