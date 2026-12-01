package com.gdg.backend.domain.common;

import com.gdg.backend.domain.DomainException;
import java.util.Arrays;
import java.util.HexFormat;

public final class ImageMediaType {
    private ImageMediaType() {}

    private static final byte[] PNG = HexFormat.of().parseHex("89504e470d0a1a0a");
    private static final byte[] JPEG = HexFormat.of().parseHex("ffd8ff");

    public static String detect(byte[] data) {
        if (startsWith(data, PNG)) return "image/png";
        if (startsWith(data, JPEG)) return "image/jpeg";
        throw new DomainException("PNG 또는 JPEG 이미지를 첨부해주세요.");
    }

    private static boolean startsWith(byte[] data, byte[] prefix) {
        return data.length >= prefix.length && Arrays.equals(data, 0, prefix.length, prefix, 0, prefix.length);
    }
}
