package com.smartmoney.service;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import com.smartmoney.client.TelegramClient;
import com.smartmoney.model.DailyReport;
import okhttp3.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.TimeUnit;

/**
 * Service for sending notifications (Feishu, file output)
 */
public class NotificationService {
    private static final Logger log = LoggerFactory.getLogger(NotificationService.class);
    private static final MediaType JSON = MediaType.parse("application/json");
    
    private final OkHttpClient httpClient;
    private final Gson gson;
    private final String feishuWebhookUrl;
    private final TelegramClient telegramClient;
    
    public NotificationService(String feishuWebhookUrl, String telegramBotToken, String telegramChatId) {
        this.feishuWebhookUrl = feishuWebhookUrl;
        this.httpClient = new OkHttpClient.Builder()
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .build();
        this.gson = new Gson();
        
        // Initialize Telegram client if configured
        if (telegramBotToken != null && !telegramBotToken.isEmpty() 
            && telegramChatId != null && !telegramChatId.isEmpty()) {
            this.telegramClient = new TelegramClient(telegramBotToken, telegramChatId);
        } else {
            this.telegramClient = null;
        }
    }
    
    /**
     * Save report to a markdown file
     */
    public void saveToFile(DailyReport report, Path outputPath) throws IOException {
        String markdown = report.toMarkdown();
        Files.writeString(outputPath, markdown);
        log.info("Report saved to: {}", outputPath);
    }
    
    /**
     * Send report to Feishu webhook
     */
    public void sendToFeishu(DailyReport report) throws IOException {
        if (feishuWebhookUrl == null || feishuWebhookUrl.isEmpty()) {
            log.warn("Feishu webhook URL not configured, skipping notification");
            return;
        }
        
        // Build Feishu message card
        JsonObject message = buildFeishuCard(report);
        
        Request request = new Request.Builder()
            .url(feishuWebhookUrl)
            .post(RequestBody.create(gson.toJson(message), JSON))
            .build();
        
        try (Response response = httpClient.newCall(request).execute()) {
            if (!response.isSuccessful()) {
                log.error("Failed to send Feishu notification: {}", response.code());
                throw new IOException("Feishu notification failed: " + response.code());
            }
            log.info("Feishu notification sent successfully");
        }
    }
    
    private JsonObject buildFeishuCard(DailyReport report) {
        JsonObject message = new JsonObject();
        message.addProperty("msg_type", "interactive");
        
        JsonObject card = new JsonObject();
        
        // Header
        JsonObject header = new JsonObject();
        JsonObject title = new JsonObject();
        title.addProperty("tag", "plain_text");
        title.addProperty("content", "📊 聪明钱日报 - " + report.date());
        header.add("title", title);
        header.addProperty("template", "blue");
        card.add("header", header);
        
        // Elements
        com.google.gson.JsonArray elements = new com.google.gson.JsonArray();
        
        // Summary
        JsonObject summaryDiv = new JsonObject();
        summaryDiv.addProperty("tag", "div");
        JsonObject summaryText = new JsonObject();
        summaryText.addProperty("tag", "lark_md");
        summaryText.addProperty("content", String.format(
            "**监控钱包**: %d 个\n**今日交易**: %d 笔",
            report.transactionsByWallet().size(),
            report.totalTransactions()
        ));
        summaryDiv.add("text", summaryText);
        elements.add(summaryDiv);
        
        // Divider
        JsonObject divider = new JsonObject();
        divider.addProperty("tag", "hr");
        elements.add(divider);
        
        // Highlights
        if (report.highlights() != null && !report.highlights().isEmpty()) {
            JsonObject highlightsDiv = new JsonObject();
            highlightsDiv.addProperty("tag", "div");
            JsonObject highlightsText = new JsonObject();
            highlightsText.addProperty("tag", "lark_md");
            StringBuilder sb = new StringBuilder("**🔥 重点关注**\n");
            for (String h : report.highlights()) {
                sb.append("• ").append(h).append("\n");
            }
            highlightsText.addProperty("content", sb.toString());
            highlightsDiv.add("text", highlightsText);
            elements.add(highlightsDiv);
            elements.add(divider);
        }
        
        // AI Analysis (truncated if too long)
        JsonObject analysisDiv = new JsonObject();
        analysisDiv.addProperty("tag", "div");
        JsonObject analysisText = new JsonObject();
        analysisText.addProperty("tag", "lark_md");
        String analysis = report.aiAnalysis();
        if (analysis.length() > 2000) {
            analysis = analysis.substring(0, 2000) + "...";
        }
        analysisText.addProperty("content", "**🤖 AI 分析**\n" + analysis);
        analysisDiv.add("text", analysisText);
        elements.add(analysisDiv);
        
        card.add("elements", elements);
        message.add("card", card);
        
        return message;
    }
    
    /**
     * Send report to Telegram
     */
    public void sendToTelegram(DailyReport report) throws IOException {
        if (telegramClient == null) {
            log.warn("Telegram not configured, skipping");
            return;
        }
        
        String message = formatForTelegram(report);
        telegramClient.sendMessage(message, "Markdown");
        log.info("Report sent to Telegram");
    }
    
    /**
     * Format report for Telegram (Markdown format)
     */
    private String formatForTelegram(DailyReport report) {
        StringBuilder sb = new StringBuilder();
        
        sb.append("📊 *聪明钱日报 - ").append(report.date()).append("*\n\n");
        
        sb.append("📈 *概览*\n");
        sb.append("• 监控钱包: ").append(report.transactionsByWallet().size()).append(" 个\n");
        sb.append("• 今日交易: ").append(report.totalTransactions()).append(" 笔\n\n");
        
        if (report.highlights() != null && !report.highlights().isEmpty()) {
            sb.append("🔥 *重点关注*\n");
            for (String h : report.highlights()) {
                sb.append("• ").append(escapeMarkdown(h)).append("\n");
            }
            sb.append("\n");
        }
        
        // 交易详情（始终显示）
        sb.append("📝 *交易详情*\n");
        report.transactionsByWallet().forEach((wallet, txs) -> {
            sb.append("\n*").append(escapeMarkdown(wallet)).append("*\n");
            if (txs == null || txs.isEmpty()) {
                sb.append("今日无交易\n");
            } else {
                int count = 0;
                for (var tx : txs) {
                    if (count >= 10) {
                        sb.append("  ... 还有 ").append(txs.size() - 10).append(" 笔\n");
                        break;
                    }
                    sb.append("• ").append(escapeMarkdown(tx.getSummary())).append("\n");
                    count++;
                }
            }
        });
        sb.append("\n");
        
        sb.append("🤖 *AI 分析*\n");
        String analysis = report.aiAnalysis() != null ? report.aiAnalysis() : "暂无分析";
        // 限制 AI 分析长度
        if (analysis.length() > 1500) {
            analysis = analysis.substring(0, 1500) + "...";
        }
        sb.append(escapeMarkdown(analysis));
        
        return sb.toString();
    }
    
    /**
     * Escape special characters for Telegram Markdown
     */
    private String escapeMarkdown(String text) {
        // Telegram Markdown V1 需要转义的字符较少
        return text
            .replace("_", "\\_")
            .replace("[", "\\[")
            .replace("`", "\\`");
    }
    
    /**
     * Print report to console
     */
    public void printToConsole(DailyReport report) {
        System.out.println("\n" + "=".repeat(60));
        System.out.println(report.toMarkdown());
        System.out.println("=".repeat(60) + "\n");
    }
}
