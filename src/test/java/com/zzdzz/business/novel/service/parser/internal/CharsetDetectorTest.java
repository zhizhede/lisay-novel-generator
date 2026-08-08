package com.zzdzz.business.novel.service.parser.internal;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.BufferedInputStream;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 字符集检测器单元测试。
 */
@DisplayName("字符集检测器")
class CharsetDetectorTest {

    @Test
    @DisplayName("UTF-8 BOM：识别为 UTF-8")
    void utf8Bom() throws IOException {
        byte[] data = {(byte) 0xEF, (byte) 0xBB, (byte) 0xBF, 'h', 'i'};
        BufferedInputStream in = new BufferedInputStream(new ByteArrayInputStream(data));
        assertEquals(StandardCharsets.UTF_8, CharsetDetector.detect(in));
    }

    @Test
    @DisplayName("UTF-16LE BOM：识别为 UTF-16LE")
    void utf16LeBom() throws IOException {
        byte[] data = {(byte) 0xFF, (byte) 0xFE, 'h', 0, 'i', 0};
        BufferedInputStream in = new BufferedInputStream(new ByteArrayInputStream(data));
        assertEquals(StandardCharsets.UTF_16LE, CharsetDetector.detect(in));
    }

    @Test
    @DisplayName("UTF-16BE BOM：识别为 UTF-16BE")
    void utf16BeBom() throws IOException {
        byte[] data = {(byte) 0xFE, (byte) 0xFF, 0, 'h', 0, 'i'};
        BufferedInputStream in = new BufferedInputStream(new ByteArrayInputStream(data));
        assertEquals(StandardCharsets.UTF_16BE, CharsetDetector.detect(in));
    }

    @Test
    @DisplayName("无 BOM 纯 ASCII：默认 UTF-8")
    void plainAscii() throws IOException {
        byte[] data = "Hello, World!".getBytes(StandardCharsets.UTF_8);
        BufferedInputStream in = new BufferedInputStream(new ByteArrayInputStream(data));
        assertEquals(StandardCharsets.UTF_8, CharsetDetector.detect(in));
    }

    @Test
    @DisplayName("无 BOM 纯中文 UTF-8：detectWithFallback 返回 UTF-8")
    void utf8Chinese() throws IOException {
        byte[] data = "凡人修仙传".getBytes(StandardCharsets.UTF_8);
        BufferedInputStream in = new BufferedInputStream(new ByteArrayInputStream(data));
        assertEquals(StandardCharsets.UTF_8, CharsetDetector.detectWithFallback(in));
    }

    @Test
    @DisplayName("GBK 编码中文：detectWithFallback 回退 GBK")
    void gbkFallback() throws IOException {
        byte[] data = "凡人修仙传".getBytes(Charset.forName("GBK"));
        // 0xC8 0xCB 0xC8 0xCB 0xCF 0xFA（GBK "凡人修"）在 UTF-8 下会抛 MalformedInputException
        BufferedInputStream in = new BufferedInputStream(new ByteArrayInputStream(data));
        Charset detected = CharsetDetector.detectWithFallback(in);
        assertEquals(Charset.forName("GBK"), detected,
                "GBK 编码中文应回退到 GBK，实际: " + detected);
    }

    @Test
    @DisplayName("open 方法：返回 BufferedReader + 自动跳过 BOM")
    void openReader() throws IOException {
        byte[] data = {(byte) 0xEF, (byte) 0xBB, (byte) 0xBF, 'h', 'i'};
        BufferedInputStream in = new BufferedInputStream(new ByteArrayInputStream(data));
        try (var reader = CharsetDetector.open(in)) {
            assertEquals("hi", reader.readLine());
        }
    }

    @Test
    @DisplayName("open 方法：GBK 文件正确读取中文")
    void openGbkReader() throws IOException {
        byte[] data = "凡人修仙传".getBytes(Charset.forName("GBK"));
        BufferedInputStream in = new BufferedInputStream(new ByteArrayInputStream(data));
        try (var reader = CharsetDetector.open(in)) {
            assertEquals("凡人修仙传", reader.readLine());
        }
    }
}