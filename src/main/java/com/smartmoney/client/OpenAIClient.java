package com.smartmoney.client;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import okhttp3.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.util.concurrent.TimeUnit;

/**
 * OpenAI API client for generating analysis
 */
public class OpenAIClient {
    private static final Logger log = LoggerFactory.getLogger(OpenAIClient.class);
    private static final MediaType JSON = MediaType.parse("application/json");
    
    private final OkHttpClient httpClient;
    private final Gson gson;
    private final String apiKey;
    private final String baseUrl;
    private final String model;
    
    public OpenAIClient(String apiKey, String baseUrl, String model) {
        this.apiKey = apiKey;
        this.baseUrl = baseUrl;
        this.model = model;
        this.httpClient = new OkHttpClient.Builder()
            .connectTimeout(60, TimeUnit.SECONDS)
            .readTimeout(120, TimeUnit.SECONDS)
            .build();
        this.gson = new Gson();
    }
    
    /**
     * Generate analysis for transaction data
     */
    public String analyze(String prompt) throws IOException {
        JsonObject requestBody = new JsonObject();
        requestBody.addProperty("model", model);
        
        JsonArray messages = new JsonArray();
        
        JsonObject systemMessage = new JsonObject();
        systemMessage.addProperty("role", "system");
        systemMessage.addProperty("content", 
            "你是一个专业的链上数据分析师。你的任务是分析聪明钱（smart money）的链上操作，" +
            "识别重要的交易模式，并给出有价值的洞察。请用中文回复，简洁明了。");
        messages.add(systemMessage);
        
        JsonObject userMessage = new JsonObject();
        userMessage.addProperty("role", "user");
        userMessage.addProperty("content", prompt);
        messages.add(userMessage);
        
        requestBody.add("messages", messages);
        requestBody.addProperty("temperature", 0.7);
        requestBody.addProperty("max_tokens", 2000);
        
        Request request = new Request.Builder()
            .url(baseUrl + "/chat/completions")
            .header("Authorization", "Bearer " + apiKey)
            .header("Content-Type", "application/json")
            .post(RequestBody.create(gson.toJson(requestBody), JSON))
            .build();
        
        try (Response response = httpClient.newCall(request).execute()) {
            if (!response.isSuccessful()) {
                String errorBody = response.body() != null ? response.body().string() : "No body";
                log.error("OpenAI request failed: {} - {}", response.code(), errorBody);
                throw new IOException("OpenAI request failed: " + response.code());
            }
            
            JsonObject json = gson.fromJson(response.body().string(), JsonObject.class);
            return json.getAsJsonArray("choices")
                .get(0).getAsJsonObject()
                .getAsJsonObject("message")
                .get("content").getAsString();
        }
    }
    
    /**
     * Build analysis prompt from transaction data
     */
    public static String buildAnalysisPrompt(String transactionSummary) {
        return String.format("""
            以下是今天监控的聪明钱钱包的交易记录：
            
            %s
            
            请分析：
            1. **重点操作**: 有哪些值得关注的大额交易或异常操作？
            2. **代币动向**: 这些钱包在买入/卖出什么代币？有什么共同点？
            3. **趋势判断**: 从这些操作中能看出什么市场信号？
            4. **行动建议**: 基于以上分析，有什么值得跟进研究的项目或代币？
            
            请简洁回答，突出重点。
            """, transactionSummary);
    }
}
