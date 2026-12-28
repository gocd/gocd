/*
 * Copyright Thoughtworks, Inc.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package com.thoughtworks.go.util;

import com.thoughtworks.go.util.FunctionalUtils.ThrowingConsumer;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.DigestOutputStream;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.HexFormat;

public class CryptoUtils {
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    private CryptoUtils() {
    }

    public static String secureRandomHex(int byteLength) {
        byte[] randomBytes = new byte[byteLength];
        SECURE_RANDOM.nextBytes(randomBytes);
        return HexFormat.of().formatHex(randomBytes);
    }

    public static String md5Hex(String data) {
        return HexFormat.of().formatHex(digest("MD5").digest(data.getBytes(StandardCharsets.UTF_8)));
    }

    public static String md5Hex(InputStream data) throws IOException {
        return md5HexWhileCopying(data, OutputStream.nullOutputStream());
    }

    public static String md5HexWhileCopying(InputStream data, OutputStream target) throws IOException {
        return md5HexWhileWriting(target, data::transferTo);
    }

    public static String md5HexWhileWriting(OutputStream target, ThrowingConsumer<OutputStream, IOException> writer) throws IOException {
        return HexFormat.of().formatHex(digestWhileWriting(digest("MD5"), target, writer));
    }

    public static String sha1Base64Url(byte[] data) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(digest("SHA-1").digest(data));
    }

    public static String sha1Base64Url(File data) throws IOException {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(digestWhileWriting(digest("SHA-1"), OutputStream.nullOutputStream(), stream -> Files.copy(data.toPath(), stream)));
    }

    public static String sha256Hex(String data) {
        return sha256Hex(data.getBytes(StandardCharsets.UTF_8));
    }

    public static String sha256Hex(byte[]... data) {
        MessageDigest digest = digest("SHA-256");
        for (byte[] bytes : data) {
            digest.update(bytes);
        }
        return HexFormat.of().formatHex(digest.digest());
    }

    public static String sha256HexWhileWriting(ThrowingConsumer<OutputStream, IOException> writer) throws IOException {
        return HexFormat.of().formatHex(digestWhileWriting(digest("SHA-256"), OutputStream.nullOutputStream(), writer));
    }

    public static String hmacSha256Hex(String key, String data) {
        return HexFormat.of().formatHex(hmacSha256(key, data));
    }

    public static String hmacSha256Base64(String key, String data) {
        return Base64.getEncoder().encodeToString(hmacSha256(key, data));
    }

    private static byte[] hmacSha256(String key, String data) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(key.getBytes(StandardCharsets.UTF_8), mac.getAlgorithm()));
            return mac.doFinal(data.getBytes(StandardCharsets.UTF_8));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    private static byte[] digestWhileWriting(MessageDigest digest, OutputStream target, ThrowingConsumer<OutputStream, IOException> writer) throws IOException {
        writer.accept(new DigestOutputStream(target, digest));
        return digest.digest();
    }

    private static MessageDigest digest(String algorithm) {
        try {
            return MessageDigest.getInstance(algorithm);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
