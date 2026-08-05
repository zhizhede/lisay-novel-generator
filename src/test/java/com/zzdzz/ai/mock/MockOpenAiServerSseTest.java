package com.zzdzz.ai.mock;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * MockOpenAiServer SSE 分支测试。
 *
 * <h3>覆盖目标</h3>
 * <ul>
 *   <li>SSE 响应头 {@code Content-Type: text/event-stream} + {@code Transfer-Encoding: chunked}</li>
 *   <li>同步分支（{@code stream=false}）仍返回 application/json（向后兼容）</li>
 *   <li>SSE chunk 格式：{@code data: {\"choices\":[...]}\n\n}</li>
 *   <li>累计输出等于拼接所有 chunk 的 content</li>
 *   <li>[DONE] 终止哨兵 + chunked 终止（{@code 0\r\n\r\n}）</li>
 *   <li>{@code finish_reason=stop} 在最后一帧</li>
 * </ul>
 *
 * <h3>测试策略</h3>
 * <p>真实起 {@link MockOpenAiServer}，用 JDK {@link Socket} 作客户端直连 raw TCP，
 * 完全跳过 HttpURLConnection 与 BufferedReader（避免 readLine 的换行符处理陷阱）。
 * byte-level 解析 chunked encoding。
 *
 * @author novel-generator
 * @since P4 D-14
 */
@DisplayName("MockOpenAiServer SSE 分支")
class MockOpenAiServerSseTest {

    private MockOpenAiServer server;
    private int port;

    @BeforeEach
    void start() throws Exception {
        server = new MockOpenAiServer(0);
        server.start();
        Thread.sleep(150);
        port = server.getPort();
        assertThat(port).isGreaterThan(0);
    }

    @AfterEach
    void stop() {
        if (server != null) server.stop();
    }

    // ─────────────────────────────────────────────────────────────
    // 非流式（向后兼容）
    // ─────────────────────────────────────────────────────────────

    @Test
    @DisplayName("同步请求仍返回 application/json（向后兼容）")
    void nonStreamReturnsJson() throws Exception {
        String body = "{\"model\":\"mock-gpt\",\"stream\":false,\"messages\":[{\"role\":\"user\",\"content\":\"hello\"}]}";
        String resp = sendRequest(body);

        // 头部 + body
        assertThat(resp).startsWith("HTTP/1.1 200");
        assertThat(resp).contains("Content-Type: application/json");
        assertThat(resp).contains("\"choices\"");
        assertThat(resp).contains("\"content\"");
    }

    // ─────────────────────────────────────────────────────────────
    // 流式
    // ─────────────────────────────────────────────────────────────

    @Test
    @DisplayName("SSE 响应头正确（含 Transfer-Encoding: chunked）")
    void streamReturnsSseHeaders() throws Exception {
        String body = "{\"model\":\"mock-gpt\",\"stream\":true,\"messages\":[{\"role\":\"user\",\"content\":\"hi\"}]}";
        // 短输入 → 流很快结束，全部读完后断开
        String resp = sendRequest(body);

        assertThat(resp).startsWith("HTTP/1.1 200");
        assertThat(resp).contains("Content-Type: text/event-stream");
        assertThat(resp).contains("Transfer-Encoding: chunked");
    }

    @Test
    @DisplayName("SSE chunk 按 token 切片，累计内容完整")
    void streamChunksAreConcatenable() throws Exception {
        // 触发"小说"分支，mock 返回固定长文案（便于断言累计内容等于文案）
        String body = "{\"model\":\"mock-gpt\",\"stream\":true,\"messages\":[{\"role\":\"user\",\"content\":\"写个故事\"}]}";
        String resp = sendRequest(body);

        List<String> dataFrames = extractSseDataFrames(resp);

        StringBuilder accumulated = new StringBuilder();
        boolean sawDone = false;
        for (String data : dataFrames) {
            if ("[DONE]".equals(data)) { sawDone = true; continue; }
            String content = extractContentField(data);
            if (content != null) accumulated.append(content);
        }

        assertThat(dataFrames.size()).isGreaterThanOrEqualTo(1);
        // mock 对"故事"关键词返回固定文案（参见 MockOpenAiServer.generateContent）
        assertThat(accumulated.toString()).contains("青石板巷");
        assertThat(accumulated.toString()).contains("玉佩");
        assertThat(sawDone).isTrue();
    }

    @Test
    @DisplayName("大文本也能正确分块（验证 splitForStreaming 算法）")
    void longTextChunksAreWellSplit() throws Exception {
        // 用不触发任何关键词的输入，让 mock 走 else 分支（user message 回写）
        StringBuilder longInput = new StringBuilder();
        for (int i = 0; i < 50; i++) longInput.append("一二三四五"); // 250 chars
        for (int i = 0; i < 50; i++) longInput.append("abcde");      // 250 chars
        // total 500 chars → mock 走 else 分支："Mock OpenAI 服务器收到你的消息：「{input}」。..."

        String body = "{\"model\":\"mock-gpt\",\"stream\":true,\"messages\":[{\"role\":\"user\",\"content\":\"" + longInput + "\"}]}";
        String resp = sendRequest(body);

        List<String> dataFrames = extractSseDataFrames(resp);
        StringBuilder rebuilt = new StringBuilder();
        for (String data : dataFrames) {
            if ("[DONE]".equals(data)) break;
            String content = extractContentField(data);
            if (content != null) rebuilt.append(content);
        }

        // mock 把 user input 嵌入响应（"Mock OpenAI 服务器收到你的消息：「{input}」..."）
        // 累计内容应包含原输入
        assertThat(rebuilt.toString()).contains(longInput.toString());
        // 应被切成多块
        long contentChunks = dataFrames.stream().filter(d -> !"[DONE]".equals(d) && extractContentField(d) != null).count();
        assertThat(contentChunks).isGreaterThan(10);
    }

    @Test
    @DisplayName("SSE 流尾部 finish_reason=stop")
    void streamEndsWithFinishReasonStop() throws Exception {
        String body = "{\"model\":\"mock-gpt\",\"stream\":true,\"messages\":[{\"role\":\"user\",\"content\":\"end\"}]}";
        String resp = sendRequest(body);

        List<String> dataFrames = extractSseDataFrames(resp);

        String lastDataFrame = null;
        for (int i = dataFrames.size() - 1; i >= 0; i--) {
            if (!"[DONE]".equals(dataFrames.get(i))) {
                lastDataFrame = dataFrames.get(i);
                break;
            }
        }
        assertThat(lastDataFrame).isNotNull();
        assertThat(lastDataFrame).contains("\"finish_reason\":\"stop\"");
    }

    // ─────────────────────────────────────────────────────────────
    // helpers
    // ─────────────────────────────────────────────────────────────

    /** 发 HTTP POST 请求，完整读取原始字节响应（直到 socket EOF 或 readTimeoutMs 触发）。 */
    private byte[] sendRequestRaw(String body) throws Exception {
        try (Socket sock = new Socket("localhost", port)) {
            sock.setSoTimeout(10000);

            OutputStream os = sock.getOutputStream();
            String req = "POST /v1/chat/completions HTTP/1.1\r\n"
                    + "Host: localhost\r\n"
                    + "Content-Type: application/json\r\n"
                    + "Content-Length: " + body.getBytes(StandardCharsets.UTF_8).length + "\r\n"
                    + "Connection: close\r\n\r\n";
            os.write(req.getBytes(StandardCharsets.UTF_8));
            os.write(body.getBytes(StandardCharsets.UTF_8));
            os.flush();

            InputStream is = sock.getInputStream();
            ByteArrayOutputStream buf = new ByteArrayOutputStream();
            byte[] chunk = new byte[4096];
            int n;
            try {
                while ((n = is.read(chunk)) >= 0) {
                    buf.write(chunk, 0, n);
                }
            } catch (java.net.SocketTimeoutException e) {
                /* 容忍超时：mock 可能很慢 */
            }
            return buf.toByteArray();
        }
    }

    /** 兼容旧调用：返回 String（UTF-8 解码）。 */
    private String sendRequest(String body) throws Exception {
        return new String(sendRequestRaw(body), StandardCharsets.UTF_8);
    }

    /**
     * 从完整 HTTP chunked 响应中提取所有 SSE data frame。
     *
     * <p>在 byte[] 层解析 chunked encoding（避免 char/byte 偏移错位），最后再转 String。
     */
    private List<String> extractSseDataFrames(String resp) {
        return extractSseDataFramesFromBytes(resp.getBytes(StandardCharsets.UTF_8));
    }

    private List<String> extractSseDataFramesFromBytes(byte[] resp) {
        // 1) 找 \r\n\r\n（HTTP 头结束）
        int headerEnd = indexOf(resp, "\r\n\r\n".getBytes(StandardCharsets.UTF_8));
        if (headerEnd < 0) return new ArrayList<>();
        int bodyStart = headerEnd + 4;

        // 2) byte-level 解析 chunked encoding
        ByteArrayOutputStream decoded = new ByteArrayOutputStream();
        int i = bodyStart;
        while (i < resp.length) {
            int crlf = indexOf(resp, "\r\n".getBytes(StandardCharsets.UTF_8), i);
            if (crlf < 0) break;
            int sizeStart = i;
            // size 行只在 ASCII（数字 + hex），可直接按 byte 切片
            int sizeLen = crlf - sizeStart;
            // 跳过前导空格
            while (sizeStart < crlf && resp[sizeStart] == ' ') sizeStart++;
            String sizeLine = new String(resp, sizeStart, sizeLen - (sizeStart - i), StandardCharsets.UTF_8);
            try {
                int chunkSize = Integer.parseInt(sizeLine.trim(), 16);
                if (chunkSize == 0) break;
                int dataStart = crlf + 2;
                int dataEnd = dataStart + chunkSize;
                if (dataEnd > resp.length) break;
                decoded.write(resp, dataStart, chunkSize);
                i = dataEnd + 2; // data + 末尾 \r\n
            } catch (NumberFormatException e) {
                break;
            }
        }

        String decodedStr = decoded.toString(StandardCharsets.UTF_8);
        List<String> frames = new ArrayList<>();
        for (String line : decodedStr.split("\n")) {
            String trimmed = line.trim();
            if (trimmed.startsWith("data:")) {
                frames.add(trimmed.substring(5).trim());
            }
        }
        return frames;
    }

    /** byte[] 中找子序列首次出现位置。 */
    private static int indexOf(byte[] haystack, byte[] needle) {
        return indexOf(haystack, needle, 0);
    }
    private static int indexOf(byte[] haystack, byte[] needle, int from) {
        for (int i = from; i <= haystack.length - needle.length; i++) {
            boolean match = true;
            for (int j = 0; j < needle.length; j++) {
                if (haystack[i + j] != needle[j]) { match = false; break; }
            }
            if (match) return i;
        }
        return -1;
    }

    /** 从 SSE JSON chunk 中提取 content 字段值（处理转义）。 */
    private String extractContentField(String json) {
        int idx = json.indexOf("\"content\":\"");
        if (idx < 0) return null;
        int start = idx + "\"content\":\"".length();
        boolean escape = false;
        for (int k = start; k < json.length(); k++) {
            char c = json.charAt(k);
            if (escape) { escape = false; continue; }
            if (c == '\\') { escape = true; continue; }
            if (c == '"') return json.substring(start, k);
        }
        return null;
    }
}