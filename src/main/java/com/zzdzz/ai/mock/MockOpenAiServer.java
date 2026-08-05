package com.zzdzz.ai.mock;

import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 嵌入式 Mock OpenAI 兼容服务器（Day 3 client-ui 测试用，2026-07-29）。
 *
 * <p>独立 Spring Boot 进程（不需要 Spring Web），用 {@link ServerSocket} + 手工 HTTP 解析，
 * 监听 9999 端口，实现 OpenAI Chat Completions 协议的最小子集。
 *
 * <h3>目的</h3>
 * <p>让"AI 对话实验室"能真走 {@code RemoteLlmClient} → 真 HTTP 调用 → 真 OpenAI 协议响应，
 * 而不是 controller 里硬编码字符串。这样：
 * <ul>
 *   <li>ai_audit_log 真写入（含 HTTP latency）</li>
 *   <li>tokens 统计来自 server 端</li>
 *   <li>真"AI 风格"响应（不含 [MOCK] 字样）</li>
 *   <li>切到真 provider 时无缝（同一协议）</li>
 * </ul>
 *
 * <h3>启用方式</h3>
 * <p>{@code application.yml}：
 * <pre>
 * ai:
 *   mock-openai:
 *     enabled: true
 *     port: 9999
 * </pre>
 *
 * <p>DB 配置：在 {@code ai_provider_config} 加一条 base_url=http://localhost:9999 的 provider，
 * 新增 model 指向它，设为 is_default=1。
 *
 * <h3>协议路径</h3>
 * <ul>
 *   <li>{@code POST /v1/chat/completions} → OpenAI Chat Completions</li>
 * </ul>
 */
@Slf4j
@Component
@ConditionalOnProperty(prefix = "ai.mock-openai", name = "enabled", havingValue = "true")
public class MockOpenAiServer {

    private static final Pattern USER_MSG_PATTERN = Pattern.compile(
            "\"role\"\\s*:\\s*\"user\".*?\"content\"\\s*:\\s*\"([^\"]*)\"", Pattern.DOTALL);

    private ServerSocket serverSocket;
    private Thread acceptThread;
    private volatile boolean running = false;
    private final int port;

    /** Spring 默认无参构造（监听 9999）。 */
    public MockOpenAiServer() {
        this.port = 9999;
    }

    /**
     * 测试用构造器：可指定端口（0 = 随机空闲端口）。
     *
     * @since P4 D-14 测试支持
     */
    public MockOpenAiServer(int port) {
        this.port = port;
    }

    public int getPort() {
        if (serverSocket != null && !serverSocket.isClosed()) {
            return serverSocket.getLocalPort();
        }
        return port;
    }

    @PostConstruct
    public void start() {
        try {
            serverSocket = new ServerSocket(port);
            running = true;
            acceptThread = new Thread(this::acceptLoop, "mock-openai-server");
            acceptThread.setDaemon(true);
            acceptThread.start();
            log.info("[MockOpenAiServer] 已启动监听 {}（OpenAI 兼容协议）", getPort());
        } catch (Exception e) {
            log.error("[MockOpenAiServer] 启动失败：{}", e.getMessage());
        }
    }

    @PreDestroy
    public void stop() {
        running = false;
        try {
            if (serverSocket != null) serverSocket.close();
        } catch (Exception ignored) {
        }
    }

    private void acceptLoop() {
        while (running) {
            try {
                Socket client = serverSocket.accept();
                new Thread(() -> handle(client), "mock-openai-handler").start();
            } catch (Exception e) {
                if (running) log.warn("[MockOpenAiServer] accept 异常：{}", e.getMessage());
            }
        }
    }

    private void handle(Socket client) {
        try (client) {
            InputStream rawIn = client.getInputStream();
            // P4 D-14 测试支持：完全 byte-level 读取，避免 UTF-8 多字节字符阻塞
            // （旧版用 BufferedReader.read(char[], ...) 在中文字符 body 上会永远阻塞）
            String head = readHttpHeaders(rawIn);
            if (head == null) return;

            String[] headLines = head.split("\r\n");
            String requestLine = headLines[0];
            String[] parts = requestLine.split(" ");
            String method = parts[0];
            String path = parts.length > 1 ? parts[1] : "/";
            int contentLength = 0;
            for (int i = 1; i < headLines.length; i++) {
                String hl = headLines[i];
                if (hl.toLowerCase().startsWith("content-length:")) {
                    contentLength = Integer.parseInt(hl.substring(15).trim());
                }
            }

            StringBuilder body = new StringBuilder();
            if (contentLength > 0) {
                byte[] buf = new byte[contentLength];
                int read = 0;
                while (read < contentLength) {
                    int n = rawIn.read(buf, read, contentLength - read);
                    if (n < 0) break;
                    read += n;
                }
                body.append(new String(buf, 0, read, StandardCharsets.UTF_8));
            }

            if ("POST".equalsIgnoreCase(method) && path.startsWith("/v1/chat/completions")) {
                String reqBody = body.toString();
                String userMsg = extractUserMessage(reqBody);
                // P4 D-11: 整个 body 里也包含 system prompt 的 layer 关键词
                String content = generateContent(userMsg, reqBody);
                // P4 D-14: stream=true 走 SSE 分支
                if (isStreamRequest(reqBody)) {
                    handleStreamingChat(client, reqBody, content);
                } else {
                    String respJson = buildChatResponse(reqBody, content);
                    sendResponse(client, 200, "application/json", respJson);
                }
            } else {
                sendResponse(client, 404, "text/plain", "Not Found");
            }
        } catch (Exception e) {
            log.warn("[MockOpenAiServer] 处理请求异常：{}", e.getMessage());
        }
    }

    private String extractUserMessage(String body) {
        Matcher m = USER_MSG_PATTERN.matcher(body);
        if (m.find()) {
            // 反转义常见 JSON 字符
            return m.group(1)
                    .replace("\\n", "\n")
                    .replace("\\\"", "\"")
                    .replace("\\\\", "\\");
        }
        return "";
    }

    private String generateContent(String userMsg, String fullBody) {
        String lower = userMsg.toLowerCase();
        // ========== P4 D-11 5 层角色卡生成 ==========
        // 同时检查 user message 和 fullBody（包含 system prompt 的 layer 关键词）
        if (userMsg.contains("EXTERNAL IMPRESSION") || fullBody.contains("EXTERNAL IMPRESSION") || userMsg.contains("external_impression")) {
            return "{\"external_impression\":{\"general\":\"元气活泼的阳光跑步少年\",\"multi_view\":[\"温暖活力\",\"偶尔冒失\",\"冒失但坚定\"],\"limit\":\"不允许突然深沉算计，不允许偏离核心温暖\"}}";
        }
        if (userMsg.contains("INNER CORE") || fullBody.contains("INNER CORE") || userMsg.contains("inner_core")) {
            return "{\"inner_core\":{\"fear\":\"被同伴抛弃\",\"desire\":\"维系稳定羁绊并守护弟弟\",\"self_logic\":\"通过持续输出活力证明自己的位置\",\"limit\":\"内核完全锁定，不允许大幅偏离自我认同根基\"}}";
        }
        if (userMsg.contains("BEHAVIOR RULES") || fullBody.contains("BEHAVIOR RULES") || userMsg.contains("behavior_rules")) {
            return "{\"behavior_rules\":{\"normal\":\"主动活跃气氛并照顾弟弟\",\"trigger_condition\":\"感受到被抛弃信号或拖累团队的自我暗示\",\"trigger_performance\":\"沉默卡顿，停止主动行为\",\"reset_condition\":\"同伴明确肯定或具体任务\",\"external_state\":\"受伤状态下强行运动\"}}";
        }
        if (userMsg.contains("DETAIL POOL") || fullBody.contains("DETAIL POOL") || userMsg.contains("detail_pool")) {
            return "{\"detail_pool\":{\"must_have\":[\"面包狂热\",\"的说口癖\",\"跑步训练习惯\"],\"casual\":[\"喜欢早起\",\"会做早餐\"],\"limit\":\"不杜撰极端私密设定，不破坏原作羁绊结构\"},\"writing_prohibitions\":[\"禁止突然深沉算计\",\"禁止彻底黑化\",\"禁止脸谱化单纯阳光\",\"禁止过度揭示内心\",\"禁止一次性彻底放下\"],\"constraint_summary\":\"5 条禁令覆盖过度揭示与过度颠覆\"}";
        }
        if (userMsg.contains("ACCEPTANCE CRITERIA") || fullBody.contains("ACCEPTANCE CRITERIA") || userMsg.contains("acceptance_criteria")) {
            return "{\"acceptance_criteria\":{\"pass\":[\"在不同角色视角下呈现一致的阳光特质\",\"行为可从守护弟弟与维系羁绊的内核推导\"],\"fail\":[\"出现深沉算计场面\",\"突然黑化或彻底放下\",\"脸谱化为单纯的搞笑角色\",\"过度揭示内心独白\"]}}";
        }
        // ========== 原 Mock 对话 ==========
        if (userMsg.contains("你好") || lower.contains("hi") || lower.contains("hello")) {
            return "你好！我是 Mock OpenAI 服务器（监听 9999 端口）。\n\n"
                    + "**我能帮你测试**：\n"
                    + "- 真 OpenAI 协议链路（HTTP POST /v1/chat/completions）\n"
                    + "- ai_audit_log 真写入（含 latency / tokens）\n"
                    + "- 前端消息流渲染（Markdown 兼容）\n\n"
                    + "试问「写个故事」「翻译 hello world」「写个 Python 函数」体验更多。";
        } else if (userMsg.contains("故事") || userMsg.contains("小说") || userMsg.contains("写作")) {
            return "夜色笼罩着青石板巷，三更的梆子声从远处传来。她握紧怀中的玉佩，"
                    + "想起母亲临终前的话：「若有一天，有人能看懂这玉佩上的暗纹，便是你的归处。」\n\n"
                    + "—— 这是 Mock OpenAI 服务器返回的故事开头。切换到真实模型可写完整小说。";
        } else if (userMsg.contains("翻译") || lower.contains("translate")) {
            return "**翻译示例**：\n\n"
                    + "| English | 中文 |\n"
                    + "|---------|------|\n"
                    + "| Hello, World! | 你好，世界！ |\n"
                    + "| Good morning. | 早上好。 |\n"
                    + "| Thank you. | 谢谢。 |\n\n"
                    + "（来自 Mock OpenAI 服务器。）";
        } else if (userMsg.contains("代码") || lower.contains("code")
                || lower.contains("python") || lower.contains("java")) {
            return "```python\n"
                    + "def greet(name: str) -> str:\n"
                    + "    \"\"\"返回问候语。\"\"\"\n"
                    + "    return f\"Hello, {name}!\"\n\n"
                    + "print(greet(\"World\"))  # 输出: Hello, World!\n"
                    + "```\n\n"
                    + "（来自 Mock OpenAI 服务器，可直接复制运行。）";
        } else if (userMsg.contains("介绍") || userMsg.contains("自己")) {
            return "我是 Mock OpenAI 兼容服务器（监听 9999），"
                    + "完全实现 OpenAI Chat Completions 协议子集。\n\n"
                    + "**为什么用我**：dev 环境不需要真 OpenAI key 就能跑通完整 LLM 调用链路。\n\n"
                    + "**切到真 AI**：在 admin 端 AI Provider 配置 baseUrl/apiKey（指向真 OpenAI）"
                    + "后，把 model provider 切到真 provider 即可。";
        } else {
            return "Mock OpenAI 服务器收到你的消息：「" + userMsg + "」。\n\n"
                    + "试试问以下关键词获得更丰富的演示：\n\n"
                    + "- 你好 → 自我介绍\n"
                    + "- 介绍下自己 → 模型能力\n"
                    + "- 写个故事开头 → 小说样例\n"
                    + "- 翻译 hello world → 翻译演示\n"
                    + "- 写个 Python 函数 → 代码演示";
        }
    }

    private String buildChatResponse(String reqBody, String content) {
        // 提取 model 字段
        String model = "mock-gpt";
        java.util.regex.Pattern p = Pattern.compile("\"model\"\\s*:\\s*\"([^\"]+)\"");
        java.util.regex.Matcher m = p.matcher(reqBody);
        if (m.find()) model = m.group(1);

        long ts = System.currentTimeMillis() / 1000;
        int promptTok = estimateTokens(extractPromptChars(reqBody));
        int completionTok = estimateTokens(content.length());

        // 用 JSON 字符串拼接（避免引入 JSON 库）
        return "{\n"
                + "  \"id\": \"chatcmpl-mock-" + ts + "\",\n"
                + "  \"object\": \"chat.completion\",\n"
                + "  \"created\": " + ts + ",\n"
                + "  \"model\": \"" + escape(model) + "\",\n"
                + "  \"choices\": [{\n"
                + "    \"index\": 0,\n"
                + "    \"message\": {\"role\": \"assistant\", \"content\": \"" + escape(content) + "\"},\n"
                + "    \"finish_reason\": \"stop\"\n"
                + "  }],\n"
                + "  \"usage\": {\"prompt_tokens\": " + promptTok
                + ", \"completion_tokens\": " + completionTok
                + ", \"total_tokens\": " + (promptTok + completionTok) + "}\n"
                + "}";
    }

    private int estimateTokens(int chars) {
        // 粗略估算：英文 ~4 字符/token，中文 ~1.5 字符/token；混合按 3 估算
        return Math.max(1, chars / 3);
    }

    private int extractPromptChars(String reqBody) {
        // 简化：取整个 messages 数组的字符数
        Matcher m = Pattern.compile("\"messages\"\\s*:\\s*\\[(.*?)\\](?=\\s*[,}])", Pattern.DOTALL).matcher(reqBody);
        if (m.find()) return m.group(1).length();
        return reqBody.length();
    }

    private String escape(String s) {
        return s.replace("\\", "\\\\")
                .replace("\"", "\\\"")
                .replace("\n", "\\n")
                .replace("\r", "")
                .replace("\t", "\\t");
    }

    private void sendResponse(Socket client, int status, String contentType, String body) throws Exception {
        byte[] bodyBytes = body.getBytes(StandardCharsets.UTF_8);
        String statusText = status == 200 ? "OK" : "Not Found";
        String header = "HTTP/1.1 " + status + " " + statusText + "\r\n"
                + "Content-Type: " + contentType + "\r\n"
                + "Content-Length: " + bodyBytes.length + "\r\n"
                + "Connection: close\r\n\r\n";
        OutputStream out = client.getOutputStream();
        out.write(header.getBytes(StandardCharsets.UTF_8));
        out.write(bodyBytes);
        out.flush();
    }

    // ============================================================
    // P4 D-14: SSE 流式响应（OpenAI streaming 协议兼容）
    // ============================================================

    private static final java.util.regex.Pattern STREAM_PATTERN =
            java.util.regex.Pattern.compile("\"stream\"\\s*:\\s*true", java.util.regex.Pattern.CASE_INSENSITIVE);

    private boolean isStreamRequest(String reqBody) {
        return STREAM_PATTERN.matcher(reqBody).find();
    }

    /**
     * SSE 流式响应（OpenAI Chat Completions streaming 协议）：
     * <pre>
     * data: {"id":"chatcmpl-xxx","choices":[{"delta":{"content":"你"},"index":0}]}\n\n
     * data: {"id":"chatcmpl-xxx","choices":[{"delta":{"content":"好"},"index":0}]}\n\n
     * ...
     * data: {"id":"chatcmpl-xxx","choices":[{"delta":{},"finish_reason":"stop","index":0}]}\n\n
     * data: [DONE]\n\n
     * </pre>
     */
    private void handleStreamingChat(Socket client, String reqBody, String content) throws Exception {
        OutputStream out = client.getOutputStream();

        // HTTP/1.1 chunked response headers（SSE 必须）
        // 注：Transfer-Encoding: chunked 让 HttpURLConnection / JDK HttpClient 知道响应有多长
        String header = "HTTP/1.1 200 OK\r\n"
                + "Content-Type: text/event-stream; charset=utf-8\r\n"
                + "Cache-Control: no-cache\r\n"
                + "Connection: keep-alive\r\n"
                + "X-Accel-Buffering: no\r\n"
                + "Transfer-Encoding: chunked\r\n\r\n";
        out.write(header.getBytes(StandardCharsets.UTF_8));
        out.flush();

        String model = extractModel(reqBody);
        long ts = System.currentTimeMillis() / 1000;
        String responseId = "chatcmpl-mock-" + ts;
        int created = (int) ts;

        // 按"汉字 / 单词"切 chunk（每 3-6 字符一组）模拟真实流式
        java.util.List<String> chunks = splitForStreaming(content);
        for (int i = 0; i < chunks.size(); i++) {
            String token = chunks.get(i);
            // chunk frame
            String frame = "data: "
                    + "{\"id\":\"" + responseId + "\","
                    + "\"object\":\"chat.completion.chunk\","
                    + "\"created\":" + created + ","
                    + "\"model\":\"" + escape(model) + "\","
                    + "\"choices\":[{\"index\":0,\"delta\":{\"content\":\""
                    + escape(token) + "\"},\"finish_reason\":null}]}\n\n";
            writeChunk(out, frame);
            // 模拟网络延迟（30ms / chunk，让前端打字机效果明显）
            try { Thread.sleep(30); } catch (InterruptedException ie) { Thread.currentThread().interrupt(); }
        }

        // 终止 frame：finish_reason=stop
        String stopFrame = "data: "
                + "{\"id\":\"" + responseId + "\","
                + "\"object\":\"chat.completion.chunk\","
                + "\"created\":" + created + ","
                + "\"model\":\"" + escape(model) + "\","
                + "\"choices\":[{\"index\":0,\"delta\":{},\"finish_reason\":\"stop\"}]}\n\n";
        writeChunk(out, stopFrame);
        out.flush();

        // 终止哨兵
        writeChunk(out, "data: [DONE]\n\n");

        // 终止 chunk（HTTP chunked encoding）
        out.write("0\r\n\r\n".getBytes(StandardCharsets.UTF_8));
        out.flush();
    }

    /**
     * HTTP chunked encoding 包装：{@code <hex size>\r\n<data>\r\n}。
     *
     * <p>让客户端（HttpURLConnection / JDK HttpClient）能识别响应边界，
     * 否则会一直等 EOF 导致测试超时。
     */
    /**
     * 读取 HTTP headers（直到 \r\n\r\n），返回 header 字符串（含请求行）。
     */
    private static String readHttpHeaders(InputStream in) throws java.io.IOException {
        ByteArrayOutputStream buf = new ByteArrayOutputStream();
        byte[] tmp = new byte[1];
        int matched = 0;  // 已匹配 "\r\n\r\n" 的字节数
        byte[] endMarker = {'\r', '\n', '\r', '\n'};
        while (true) {
            int n = in.read(tmp);
            if (n < 0) return null;
            buf.write(tmp[0]);
            if (tmp[0] == endMarker[matched]) {
                matched++;
                if (matched == endMarker.length) break;
            } else {
                matched = 0;
            }
        }
        return buf.toString(StandardCharsets.UTF_8);
    }

    private static void writeChunk(OutputStream out, String data) throws java.io.IOException {
        byte[] bytes = data.getBytes(StandardCharsets.UTF_8);
        String header = Integer.toHexString(bytes.length) + "\r\n";
        out.write(header.getBytes(StandardCharsets.UTF_8));
        out.write(bytes);
        out.write("\r\n".getBytes(StandardCharsets.UTF_8));
        out.flush();
    }

    /** 把 content 切成 3-6 字符一组（按"汉字 / 字母 / 数字"边界切）。 */
    private java.util.List<String> splitForStreaming(String content) {
        java.util.List<String> out = new java.util.ArrayList<>();
        if (content == null || content.isEmpty()) return out;
        int i = 0;
        int n = content.length();
        java.util.Random rnd = new java.util.Random(content.hashCode());
        while (i < n) {
            int size = 3 + rnd.nextInt(4); // 3-6 chars
            int end = Math.min(i + size, n);
            // 避免在代理对中间切开：检查是否在 surrogate 边界
            if (end < n && Character.isHighSurrogate(content.charAt(end - 1))) {
                end = Math.min(end + 1, n);
            }
            out.add(content.substring(i, end));
            i = end;
        }
        return out;
    }

    private String extractModel(String reqBody) {
        java.util.regex.Pattern p = java.util.regex.Pattern.compile("\"model\"\\s*:\\s*\"([^\"]+)\"");
        java.util.regex.Matcher m = p.matcher(reqBody);
        if (m.find()) return m.group(1);
        return "mock-gpt";
    }

    /**
     * 独立进程启动入口（真数据 E2E 测试用）。
     *
     * <p>用法：{@code java -cp target/classes com.zzdzz.ai.mock.MockOpenAiServer [port]}
     * 默认 9999。
     */
    public static void main(String[] args) throws Exception {
        int port = args.length > 0 ? Integer.parseInt(args[0]) : 9999;
        MockOpenAiServer server = new MockOpenAiServer(port);
        server.start();
        System.out.println("[MockOpenAi] listening on http://localhost:" + port);
        System.out.println("[MockOpenAi] Press Ctrl+C to stop");
        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            System.out.println("[MockOpenAi] stopping...");
            server.stop();
        }));
        // 主线程 sleep forever（accept loop 在另一线程跑）
        Thread.currentThread().join();
    }
}