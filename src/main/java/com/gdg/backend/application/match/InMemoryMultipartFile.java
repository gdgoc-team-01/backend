package com.gdg.backend.application.match;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import org.springframework.web.multipart.MultipartFile;

/** 메모리에 있는 사진 바이트를 MultipartFile처럼 AI 서버 요청에 실어 보내기 위한 어댑터. */
final class InMemoryMultipartFile implements MultipartFile {

    private final byte[] content;
    private final String contentType;

    InMemoryMultipartFile(byte[] content, String contentType) {
        this.content = content;
        this.contentType = contentType;
    }

    @Override
    public String getName() {
        return "image";
    }

    @Override
    public String getOriginalFilename() {
        return "image";
    }

    @Override
    public String getContentType() {
        return contentType;
    }

    @Override
    public boolean isEmpty() {
        return content.length == 0;
    }

    @Override
    public long getSize() {
        return content.length;
    }

    @Override
    public byte[] getBytes() {
        return content;
    }

    @Override
    public InputStream getInputStream() {
        return new ByteArrayInputStream(content);
    }

    @Override
    public void transferTo(File dest) throws IOException {
        Files.write(dest.toPath(), content);
    }
}
