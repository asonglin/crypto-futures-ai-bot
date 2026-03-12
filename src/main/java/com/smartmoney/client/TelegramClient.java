package com.smartmoney.client;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import okhttp3.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.util.concurrent.TimeUnit;

/**
 * Telegram Bot API client
 */
public class TelegramClient {
    private static final Logger log = LoggerFactory.getLogger(TelegramClient.class);
    private static final String BASE_URL = "https://api.telegram.org/bot";
    
    private final OkHttpClient httpClient;
    private final Gson gson;
    private final String botToken;
    private final String chatId;
    
    public TelegramClient(String botToken, String chatId) {
        this.botToken = botToken;
        this.chatId = chatId;
        this.httpClient = new OkHttpClient.Builder()
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .build();
        this.gson = new Gson();
    }
    
    /**
     * Send a message to the configured chat
     */
    public void sendMessage(String text) throws IOException {
        sendMessage(text, "Markdown");
    }
    
    /**
     * Send a message with specific parse mode
     */
    public void sendMessage(String text, String parseMode) throws IOException {
        if (botToken == null || botToken.isEmpty() || chatId == null || chatId.isEmpty()) {
            log.warn("Telegram not configured, skipping");
            return;
        }
        
        // Telegram 消息限制 4096 字符，需要分段发送
        int maxLength = 4000;
        
        if (text.length() <= maxLength) {
            doSendMessage(text, parseMode);
        } else {
            // 分段发送
            int start = 0;
            int part = 1;
            while (start < text.length()) {
                int end = Math.min(start + maxLength, text.length());
                
                // 尝试在换行处截断
                if (end < text.length()) {
                    int lastNewline = text.lastIndexOf("\n", end);
                    if (lastNewline > start + maxLength / 2) {
                        end = lastNewline + 1;
                    }
                }
                
                String chunk = text.substring(start, end);
                if (part > 1) {
                    chunk = "(续...)\n\n" + chunk;
                }
                
                doSendMessage(chunk, parseMode);
                start = end;
                part++;
                
                // 避免触发 rate limit
                try {
                    Thread.sleep(500);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }
        }
    }
    
    private void doSendMessage(String text, String parseMode) throws IOException {
        String url = BASE_URL + botToken + "/sendMessage";
        
        JsonObject body = new JsonObject();
        body.addProperty("chat_id", chatId);
        body.addProperty("text", text);
        if (parseMode != null && !parseMode.isEmpty()) {
            body.addProperty("parse_mode", parseMode);
        }
        body.addProperty("disable_web_page_preview", true);
        
        Request request = new Request.Builder()
            .url(url)
            .post(RequestBody.create(
                gson.toJson(body), 
                MediaType.parse("application/json")
            ))
            .build();
        
        try (Response response = httpClient.newCall(request).execute()) {
            String responseBody = response.body() != null ? response.body().string() : "";
            
            if (!response.isSuccessful()) {
                log.error("Telegram send failed: {} - {}", response.code(), responseBody);
                throw new IOException("Telegram send failed: " + response.code());
            }
            
            JsonObject result = gson.fromJson(responseBody, JsonObject.class);
            if (!result.get("ok").getAsBoolean()) {
                throw new IOException("Telegram error: " + result.get("description").getAsString());
            }
            
            log.info("Telegram message sent successfully");
        }
    }
    
    /**
     * Test connection
     */
    public boolean testConnection() {
        try {
            String url = BASE_URL + botToken + "/getMe";
            Request request = new Request.Builder().url(url).build();
            
            try (Response response = httpClient.newCall(request).execute()) {
                if (response.isSuccessful()) {
                    String body = response.body().string();
                    JsonObject result = gson.fromJson(body, JsonObject.class);
                    if (result.get("ok").getAsBoolean()) {
                        String botName = result.getAsJsonObject("result").get("username").getAsString();
                        log.info("Telegram bot connected: @{}", botName);
                        return true;
                    }
                }
            }
        } catch (Exception e) {
            log.error("Telegram connection test failed: {}", e.getMessage());
        }
        return false;
    }
}
