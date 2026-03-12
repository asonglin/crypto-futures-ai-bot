package com.smartmoney.stock;

import com.smartmoney.client.OpenAIClient;
import com.smartmoney.client.TelegramClient;
import com.smartmoney.stock.FundamentalAnalyzer.StockAnalysis;
import com.smartmoney.util.ConfigLoader;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.*;

/**
 * A股扫描器
 * 
 * Usage:
 *   在 IDEA 中运行此类
 * 
 * 功能：
 *   1. 分析指定股票
 *   2. 扫描基本面改善的股票
 *   3. 生成 AI 投资建议
 */
public class StockScanner {
    private static final Logger log = LoggerFactory.getLogger(StockScanner.class);
    
    // 自选股列表（可以自定义）
    private static final List<String> WATCHLIST = List.of(
        "600732",  // 爱旭股份 (acc 持有)
        "600519",  // 贵州茅台
        "000858",  // 五粮液
        "300750",  // 宁德时代
        "002594",  // 比亚迪
        "601012",  // 隆基绿能
        "600036",  // 招商银行
        "000001",  // 平安银行
        "002415",  // 海康威视
        "300059"   // 东方财富
    );
    
    public static void main(String[] args) {
        try {
            ConfigLoader config = new ConfigLoader();
            
            AStockClient stockClient = new AStockClient();
            FundamentalAnalyzer analyzer = new FundamentalAnalyzer(stockClient);
            
            StringBuilder report = new StringBuilder();
            report.append("📈 A股基本面分析报告\n");
            report.append("====================\n\n");
            
            String mode = args.length > 0 ? args[0] : "watchlist";
            
            List<StockAnalysis> results;
            
            if (mode.equals("single") && args.length > 1) {
                // 分析单只股票
                String code = args[1];
                log.info("Analyzing stock: {}", code);
                StockAnalysis analysis = analyzer.analyzeStock(code);
                results = analysis != null ? List.of(analysis) : List.of();
                
            } else if (mode.equals("gainers")) {
                // 从涨幅榜筛选
                log.info("Scanning top gainers...");
                results = analyzer.scanFromTopGainers(30);
                
            } else {
                // 扫描自选股
                log.info("Scanning watchlist...");
                results = analyzer.scanFundamentalImprovement(WATCHLIST);
            }
            
            if (results.isEmpty()) {
                report.append("暂无符合条件的股票\n");
            } else {
                // 分类展示
                List<StockAnalysis> strongBuy = results.stream()
                    .filter(a -> a.score() >= 80)
                    .toList();
                    
                List<StockAnalysis> buy = results.stream()
                    .filter(a -> a.score() >= 65 && a.score() < 80)
                    .toList();
                    
                List<StockAnalysis> neutral = results.stream()
                    .filter(a -> a.score() >= 50 && a.score() < 65)
                    .toList();
                
                if (!strongBuy.isEmpty()) {
                    report.append("🌟 强烈推荐\n");
                    report.append("-----------\n");
                    for (StockAnalysis a : strongBuy) {
                        report.append(formatBrief(a)).append("\n");
                    }
                    report.append("\n");
                }
                
                if (!buy.isEmpty()) {
                    report.append("👍 推荐关注\n");
                    report.append("-----------\n");
                    for (StockAnalysis a : buy) {
                        report.append(formatBrief(a)).append("\n");
                    }
                    report.append("\n");
                }
                
                if (!neutral.isEmpty()) {
                    report.append("➡️ 中性观望\n");
                    report.append("-----------\n");
                    for (StockAnalysis a : neutral) {
                        report.append(formatBrief(a)).append("\n");
                    }
                    report.append("\n");
                }
                
                // 详细分析排名第一的股票
                if (!results.isEmpty()) {
                    StockAnalysis top = results.get(0);
                    report.append("\n📋 重点分析: ").append(top.name()).append("\n");
                    report.append("================\n");
                    report.append(analyzer.generateReport(top));
                }
            }
            
            // AI 分析（如果配置了）
            String aiKey = config.get("openai.api.key");
            if (aiKey != null && !aiKey.isEmpty() && !aiKey.startsWith("YOUR_") && !results.isEmpty()) {
                try {
                    report.append("\n🤖 AI 投资建议\n");
                    report.append("==============\n");
                    
                    OpenAIClient aiClient = new OpenAIClient(
                        aiKey,
                        config.get("openai.api.base", "https://api.openai.com/v1"),
                        config.get("openai.model", "gpt-4o")
                    );
                    
                    String prompt = buildAIPrompt(results);
                    String aiAnalysis = aiClient.analyze(prompt);
                    report.append(aiAnalysis);
                } catch (Exception e) {
                    log.warn("AI analysis failed: {}", e.getMessage());
                }
            }
            
            // 输出
            System.out.println(report);
            
            // 发送到 Telegram
            String botToken = config.get("telegram.bot.token");
            String chatId = config.get("telegram.chat.id");
            
            if (botToken != null && !botToken.isEmpty() && chatId != null && !chatId.isEmpty()) {
                TelegramClient telegram = new TelegramClient(botToken, chatId);
                telegram.sendMessage(report.toString(), "");
                log.info("Report sent to Telegram");
            }
            
            log.info("Stock scan complete!");
            
        } catch (Exception e) {
            log.error("Stock scan failed", e);
            e.printStackTrace();
        }
    }
    
    private static String formatBrief(StockAnalysis a) {
        StringBuilder sb = new StringBuilder();
        sb.append(String.format("%s (%s) ", a.name(), a.code()));
        
        if (a.quote() != null && a.quote().price() != null) {
            sb.append(String.format("%.2f ", a.quote().price()));
            if (a.quote().changePercent() != null) {
                sb.append(String.format("(%+.1f%%) ", a.quote().changePercent()));
            }
        }
        
        sb.append(String.format("[%d分]", a.score()));
        
        // 简短亮点
        if (!a.highlights().isEmpty()) {
            sb.append(" ").append(a.highlights().get(0));
        }
        
        return sb.toString();
    }
    
    private static String buildAIPrompt(List<StockAnalysis> analyses) {
        StringBuilder sb = new StringBuilder();
        sb.append("以下是今日 A 股基本面分析结果，请给出投资建议：\n\n");
        
        for (StockAnalysis a : analyses.stream().limit(5).toList()) {
            sb.append(String.format("【%s (%s)】评分 %d\n", a.name(), a.code(), a.score()));
            
            if (a.financial() != null) {
                if (a.financial().profitGrowth() != null) {
                    sb.append(String.format("  利润增长: %+.1f%%\n", a.financial().profitGrowth()));
                }
                if (a.financial().roe() != null) {
                    sb.append(String.format("  ROE: %.1f%%\n", a.financial().roe()));
                }
            }
            
            if (a.quote() != null && a.quote().pe() != null) {
                sb.append(String.format("  PE: %.1f\n", a.quote().pe()));
            }
            
            if (!a.highlights().isEmpty()) {
                sb.append("  亮点: ").append(String.join(", ", a.highlights())).append("\n");
            }
            if (!a.risks().isEmpty()) {
                sb.append("  风险: ").append(String.join(", ", a.risks())).append("\n");
            }
            sb.append("\n");
        }
        
        sb.append("请分析：\n");
        sb.append("1. 哪些股票值得重点关注？为什么？\n");
        sb.append("2. 有什么潜在风险需要注意？\n");
        sb.append("3. 给出简短的操作建议\n");
        
        return sb.toString();
    }
}
