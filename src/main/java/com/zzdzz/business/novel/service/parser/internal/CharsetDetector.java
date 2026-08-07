package com.zzdzz.business.novel.service.parser.internal;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.Charset;
import java.nio.charset.MalformedInputException;
import java.nio.charset.StandardCharsets;

/**
 * 字符集检测器（设计文档 §4.3）。
 *
 * <h2>检测策略</h2>
 * <ol>
 *   <li><b>BOM 检测</b>：读前 4 字节，识别 UTF-8/UTF-16LE/UTF-16BE BOM</li>
 *   <li><b>默认 UTF-8</b>：无 BOM → 默认 UTF-8</li>
 *   <li><b>异常回退 GBK</b>：UTF-8 解析抛 {@link MalformedInputException} → 回退 GBK</li>
 * </ol>
 *
 * <h2>性能注意</h2>
 * <p>{@link #detectAndOpen(InputStream)} 会先尝试 UTF-8，
 * 失败时回退 GBK；流会被读一次检测，所以调用方应传入支持 mark/reset 的流
 * （如 {@link java.io.BufferedInputStream}）。</p>
 *
 * @author novel-generator
 * @since 2026-08-08
 */
public final class CharsetDetector {

    /** UTF-8 BOM */
    private static final byte[] UTF8_BOM = {(byte) 0xEF, (byte) 0xBB, (byte) 0xBF};

    /** UTF-16LE BOM */
    private static final byte[] UTF16LE_BOM = {(byte) 0xFF, (byte) 0xFE};

    /** UTF-16BE BOM */
    private static final byte[] UTF16BE_BOM = {(byte) 0xFE, (byte) 0xFF};

    /** 探测样本大小（字节） */
    private static final int SAMPLE_SIZE = 4096;

    private CharsetDetector() {
    }

    /**
     * 仅做 BOM 检测，无法识别时返回 UTF-8。
     *
     * @param in 输入流（需支持 mark/reset）
     * @return 字符集
     */
    public static Charset detect(InputStream in) throws IOException {
        if (!in.markSupported()) {
            return StandardCharsets.UTF_8;
        }
        in.mark(4);
        byte[] bom = new byte[4];
        int read = in.read(bom);
        in.reset();
        if (read >= 3 && startsWith(bom, UTF8_BOM)) {
            return StandardCharsets.UTF_8;
        }
        if (read >= 2 && startsWith(bom, UTF16LE_BOM)) {
            return StandardCharsets.UTF_16LE;
        }
        if (read >= 2 && startsWith(bom, UTF16BE_BOM)) {
            return StandardCharsets.UTF_16BE;
        }
        return StandardCharsets.UTF_8;
    }

    /**
     * 带 GBK 回退的探测：先按 BOM/默认 UTF-8，失败则回退 GBK。
     *
     * @param in 输入流（需支持 mark/reset）
     * @return 最终字符集（UTF-8 / UTF-16LE / UTF-16BE / GBK）
     */
    public static Charset detectWithFallback(InputStream in) throws IOException {
        Charset charset = detect(in);
        if (charset != StandardCharsets.UTF_8) {
            return charset;
        }
        // UTF-8 检测：用 1KB 样本试解码，捕获 MalformedInputException
        if (!in.markSupported()) {
            return charset;
        }
        in.mark(SAMPLE_SIZE + 4);
        byte[] sample = new byte[SAMPLE_SIZE];
        int read = in.read(sample);
        in.reset();
        if (read <= 0) {
            return charset;
        }
        try {
            StandardCharsets.UTF_8.newDecoder().decode(
                    java.nio.ByteBuffer.wrap(sample, 0, read));
            return StandardCharsets.UTF_8;
        } catch (MalformedInputException e) {
            // UTF-8 解码失败，回退 GBK
            return Charset.forName("GBK");
        }
    }

    /**
     * 一站式方法：探测字符集 + 用该字符集打开 BufferedReader。
     *
     * @param in 输入流（会被消费，注意 mark/reset）
     * @return BufferedReader（已跳过 BOM）
     */
    public static BufferedReader open(InputStream in) throws IOException {
        // 1. 探测字符集（含 BOM 识别）
        Charset charset = detectWithFallback(in);
        // 2. 手动跳过 BOM（UTF-8 BOM 是 3 字节；UTF-16 是 2 字节）
        //    注意：Java 的 UTF_8 字符集不会自动跳过 BOM，需要 InputStreamReader 包装前手动 skip
        int bomSize = 0;
        if (charset == StandardCharsets.UTF_8
                || charset == StandardCharsets.UTF_16LE
                || charset == StandardCharsets.UTF_16BE) {
            if (in.markSupported()) {
                in.mark(4);
                byte[] head = new byte[4];
                int read = in.read(head);
                in.reset();
                if (read >= 3 && head[0] == (byte) 0xEF && head[1] == (byte) 0xBB && head[2] == (byte) 0xBF) {
                    bomSize = 3;
                } else if (read >= 2 && head[0] == (byte) 0xFF && head[1] == (byte) 0xFE) {
                    bomSize = 2;
                } else if (read >= 2 && head[0] == (byte) 0xFE && head[1] == (byte) 0xFF) {
                    bomSize = 2;
                }
                if (bomSize > 0) {
                    long skipped = in.skip(bomSize);
                    if (skipped != bomSize) {
                        // BOM 跳过失败（流短或不支持 skip）→ 继续让后续解码器处理
                    }
                }
            }
        }
        return new BufferedReader(new InputStreamReader(in, charset), 8192);
    }

    private static boolean startsWith(byte[] data, byte[] prefix) {
        if (data.length < prefix.length) return false;
        for (int i = 0; i < prefix.length; i++) {
            if (data[i] != prefix[i]) return false;
        }
        return true;
    }
}