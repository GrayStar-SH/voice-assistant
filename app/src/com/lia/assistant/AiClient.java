package com.lia.assistant;

import android.os.Handler;
import android.os.Looper;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** 通用 AI 客户端：OpenAI 兼容 /chat/completions，只用 HttpURLConnection + org.json。 */
public final class AiClient {

    public interface Callback {
        void onDelta(String fullSoFar);
        void onDone(String full);
        void onError(String message);
    }

    private static final ExecutorService POOL = Executors.newFixedThreadPool(2);
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private AiClient() {}

    /** 兼容任意 OpenAI 风格接口：baseUrl 填到 /v1 或 /chat/completions 都行 */
    public static void chat(final String apiKey, final String baseUrl, final String model,
                            final String systemPrompt,
                            final JSONArray history, final Callback cb) {
        POOL.execute(() -> {
            HttpURLConnection conn = null;
            try {
                JSONObject body = new JSONObject();
                body.put("model", model);
                body.put("stream", true);
                body.put("temperature", 1.1);
                body.put("max_tokens", 700);

                JSONArray messages = new JSONArray();
                if (systemPrompt != null && systemPrompt.length() > 0) {
                    JSONObject sys = new JSONObject();
                    sys.put("role", "system");
                    sys.put("content", systemPrompt);
                    messages.put(sys);
                }
                for (int i = 0; i < history.length(); i++) {
                    messages.put(history.getJSONObject(i));
                }
                body.put("messages", messages);

                byte[] payload = body.toString().getBytes(StandardCharsets.UTF_8);
                conn = (HttpURLConnection) new URL(endpoint(baseUrl)).openConnection();
                conn.setRequestMethod("POST");
                conn.setConnectTimeout(20000);
                conn.setReadTimeout(90000);
                conn.setDoOutput(true);
                conn.setRequestProperty("Content-Type", "application/json; charset=utf-8");
                conn.setRequestProperty("Accept", "text/event-stream");
                conn.setRequestProperty("Authorization", "Bearer " + apiKey.trim());

                try (OutputStream os = conn.getOutputStream()) {
                    os.write(payload);
                    os.flush();
                }

                int code = conn.getResponseCode();
                Diag.log("HTTP " + code + " · " + endpoint(baseUrl) + " · model=" + model);
                if (code != 200) {
                    String raw = readAll(code >= 400 ? conn.getErrorStream() : conn.getInputStream());
                    Diag.log("HTTP body: " + raw);
                    postError(cb, friendlyCode(code, raw));
                    return;
                }

                BufferedReader reader = new BufferedReader(new InputStreamReader(conn.getInputStream(), StandardCharsets.UTF_8));
                StringBuilder full = new StringBuilder();
                String line;
                while ((line = reader.readLine()) != null) {
                    if (!line.startsWith("data:")) continue;
                    String data = line.substring(5).trim();
                    if (data.isEmpty()) continue;
                    if ("[DONE]".equals(data)) break;
                    try {
                        JSONObject chunk = new JSONObject(data);
                        JSONArray choices = chunk.optJSONArray("choices");
                        if (choices == null || choices.length() == 0) continue;
                        JSONObject delta = choices.getJSONObject(0).optJSONObject("delta");
                        if (delta == null) continue;
                        String piece = delta.optString("content", "");
                        if (piece.isEmpty()) continue;
                        full.append(piece);
                        final String snapshot = full.toString();
                        MAIN.post(() -> cb.onDelta(snapshot));
                    } catch (Exception ignore) {
                        // 单个分片解析失败不影响整体
                    }
                }
                reader.close();

                final String result = full.toString().trim();
                MAIN.post(() -> {
                    if (result.isEmpty()) cb.onError("会长没有说话…（返回为空）");
                    else cb.onDone(result);
                });
            } catch (Exception e) {
                Diag.log("HTTP 异常: " + e);
                postError(cb, friendlyException(e));
            } finally {
                if (conn != null) conn.disconnect();
            }
        });
    }

    public static String endpoint(String baseUrl) {
        String b = baseUrl == null ? "" : baseUrl.trim();
        if (b.isEmpty()) b = "https://api.deepseek.com";
        while (b.endsWith("/")) b = b.substring(0, b.length() - 1);
        if (b.endsWith("/chat/completions")) return b;
        if (b.endsWith("/v1")) return b + "/chat/completions";
        return b + "/chat/completions";
    }

    private static void postError(final Callback cb, final String msg) {
        MAIN.post(() -> cb.onError(msg));
    }

    private static String readAll(InputStream in) {
        if (in == null) return "";
        try (BufferedReader r = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            StringBuilder sb = new StringBuilder();
            String l;
            while ((l = r.readLine()) != null && sb.length() < 4000) sb.append(l);
            return sb.toString();
        } catch (Exception e) {
            return "";
        }
    }

    private static String friendlyCode(int code, String raw) {
        String hint = "";
        try {
            JSONObject err = new JSONObject(raw).optJSONObject("error");
            if (err != null) hint = err.optString("message", "");
        } catch (Exception ignore) {}
        switch (code) {
            case 401: return "API Key 不对（401）。点右上角齿轮重新填一次。";
            case 402: return "账户余额不足（402），去服务商后台充值。";
            case 429: return "请求太频繁了（429），等我喘口气。";
            case 500:
            case 502:
            case 503: return "服务器忙（" + code + "），稍后再试。";
            default: return "请求失败 HTTP " + code + (hint.isEmpty() ? "" : "：" + hint);
        }
    }

    private static String friendlyException(Exception e) {
        String m = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
        if (m.contains("Unable to resolve host") || m.contains("UnknownHost")) return "连不上网，检查一下网络。";
        if (m.contains("timeout") || m.contains("timed out")) return "网络超时了，再试一次。";
        return "出错了：" + m;
    }
}
