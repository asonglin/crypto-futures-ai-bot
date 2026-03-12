package com.smartmoney.stock;

import com.smartmoney.client.OpenAIClient;
import com.smartmoney.client.TelegramClient;
import com.smartmoney.stock.FundamentalScreener.*;
import com.smartmoney.stock.MarketActivityScreener.*;
import com.smartmoney.util.ConfigLoader;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.stream.Collectors;

/**
 * A股全市场基本面扫描
 * 
 * 功能：
 * 1. 扫描业绩预增/预盈公告
 * 2. 扫描业绩快报超预期
 * 3. 扫描业绩拐点（扭亏为盈、增速转正）
 * 4. 扫描北向资金大幅加仓
 * 5. AI 分析推荐
 * 
 * Usage:
 *   在 IDEA 中运行此类
 */
public class MarketScreener {
    private static final Logger log = LoggerFactory.getLogger(MarketScreener.class);
    
    public static void main(String[] args) {
        try {
            ConfigLoader config = new ConfigLoader();
            FundamentalScreener screener = new FundamentalScreener();
            
            // 支持命令行参数指定天数，默认7天
            int days = 7;
            if (args.length > 0) {
                try {
                    days = Integer.parseInt(args[0]);
                } catch (NumberFormatException e) {
                    log.warn("Invalid days argument, using default 7");
                }
            }
            
            log.info("Starting market-wide fundamental screening (last {} days)...", days);
            
            // 生成筛选报告
            ScreeningReport report = screener.generateReport(days);
            
            // 市场活动报告
            MarketActivityScreener activityScreener = new MarketActivityScreener();
            ActivityReport activityReport = activityScreener.generateReport(days);
            
            StringBuilder output = new StringBuilder();
            output.append(report.toTelegram());
            output.append("\n");
            output.append(activityReport.toTelegram());
            
            // AI 分析
            String aiKey = config.get("openai.api.key");
            if (aiKey != null && !aiKey.isEmpty() && !aiKey.startsWith("YOUR_")) {
                try {
                    output.append("\n🤖 AI 选股建议\n");
                    output.append("==============\n");
                    
                    OpenAIClient aiClient = new OpenAIClient(
                        aiKey,
                        config.get("openai.api.base", "https://api.openai.com/v1"),
                        config.get("openai.model", "gpt-4o")
                    );
                    
                    String prompt = buildAIPrompt(report);
                    String aiAnalysis = aiClient.analyze(prompt);
                    output.append(aiAnalysis);
                } catch (Exception e) {
                    log.warn("AI analysis failed: {}", e.getMessage());
                }
            }
            
            // 输出
            System.out.println(output);
            
            // 发送到 Telegram
            String botToken = config.get("telegram.bot.token");
            String chatId = config.get("telegram.chat.id");
            
            if (botToken != null && !botToken.isEmpty() && chatId != null && !chatId.isEmpty()) {
                TelegramClient telegram = new TelegramClient(botToken, chatId);
                telegram.sendMessage(output.toString(), "");
                log.info("Report sent to Telegram");
            }
            
            log.info("Market screening complete!");
            
        } catch (Exception e) {
            log.error("Market screening failed", e);
            e.printStackTrace();
        }
    }
    
    private static String buildAIPrompt(ScreeningReport report) {
        StringBuilder sb = new StringBuilder();
        sb.append("以下是今日 A 股基本面变化扫描结果，请分析并给出投资建议：\n\n");
        
        // 业绩预告
        if (!report.forecasts().isEmpty()) {
            sb.append("【业绩预增/扭亏】\n");
            for (var alert : report.forecasts().stream().limit(5).toList()) {
                sb.append(String.format("- %s (%s): %s", alert.name(), alert.code(), alert.type()));
                if (alert.changeMin() != null) {
                    sb.append(String.format(", 预计变动 %.0f%%", alert.changeMin()));
                }
                sb.append("\n");
            }
            sb.append("\n");
        }
        
        // 业绩拐点
        if (!report.turnarounds().isEmpty()) {
            sb.append("【业绩拐点】\n");
            for (var stock : report.turnarounds().stream().limit(5).toList()) {
                sb.append(String.format("- %s (%s): %s", stock.name(), stock.code(), stock.turnaroundType()));
                if (stock.profitGrowth() != null) {
                    sb.append(String.format(", 净利润增长 %.1f%%", stock.profitGrowth()));
                }
                sb.append("\n");
            }
            sb.append("\n");
        }
        
        // 北向资金
        if (!report.northbound().isEmpty()) {
            sb.append("【北向资金大幅加仓】\n");
            for (var change : report.northbound().stream().limit(5).toList()) {
                sb.append(String.format("- %s (%s): 增持 %.1f%%\n", 
                    change.name(), change.code(), change.addSharesAmp()));
            }
            sb.append("\n");
        }
        
        sb.append("请分析：\n");
        sb.append("1. 哪些股票的基本面变化最值得关注？为什么？\n");
        sb.append("2. 这些变化是否可持续？有什么风险？\n");
        sb.append("3. 给出 3-5 只值得深入研究的股票及理由\n");
        sb.append("4. 操作建议（买入/观望/等待回调等）\n");
        
        return sb.toString();
    }
}
