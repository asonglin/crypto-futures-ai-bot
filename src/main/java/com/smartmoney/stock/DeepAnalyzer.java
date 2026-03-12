package com.smartmoney.stock;

import com.smartmoney.client.OpenAIClient;
import com.smartmoney.client.TelegramClient;
import com.smartmoney.stock.AStockClient.*;
import com.smartmoney.util.ConfigLoader;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.*;

/**
 * AI 深度分析器
 * 
 * 功能：
 * 1. 个股深度分析（财报解读、估值分析、行业对比）
 * 2. 每日投研简报生成
 * 3. 投资机会总结
 * 
 * Usage:
 *   java DeepAnalyzer <code>          分析单只股票
 *   java DeepAnalyzer daily           生成每日简报
 */
public class DeepAnalyzer {
    private static final Logger log = LoggerFactory.getLogger(DeepAnalyzer.class);
    
    private final AStockClient stockClient;
    private final OpenAIClient aiClient;
    
    public DeepAnalyzer(AStockClient stockClient, OpenAIClient aiClient) {
        this.stockClient = stockClient;
        this.aiClient = aiClient;
    }
    
    /**
     * 个股深度分析
     */
    public String analyzeStock(String code) {
        try {
            log.info("Deep analyzing stock: {}", code);
            
            // 获取数据
            StockQuote quote = stockClient.getQuote(code);
            FinancialData financial = stockClient.getFinancialData(code);
            NorthboundHolding northbound = stockClient.getNorthboundHolding(code);
            
            if (quote == null) {
                return "无法获取股票数据: " + code;
            }
            
            // 构建分析提示
            StringBuilder prompt = new StringBuilder();
            prompt.append("请对以下 A 股进行深度投资分析：\n\n");
            
            prompt.append(String.format("【股票信息】\n"));
            prompt.append(String.format("名称: %s (%s)\n", quote.name(), code));
            if (quote.price() != null) prompt.append(String.format("现价: %.2f\n", quote.price()));
            if (quote.changePercent() != null) prompt.append(String.format("涨跌幅: %+.2f%%\n", quote.changePercent()));
            if (quote.marketCap() != null) prompt.append(String.format("总市值: %.0f亿\n", quote.marketCap()));
            if (quote.pe() != null) prompt.append(String.format("市盈率(PE): %.1f\n", quote.pe()));
            if (quote.pb() != null) prompt.append(String.format("市净率(PB): %.2f\n", quote.pb()));
            prompt.append("\n");
            
            if (financial != null) {
                prompt.append(String.format("【最新财报】(%s)\n", financial.reportDate()));
                if (financial.revenue() != null) {
                    prompt.append(String.format("营收: %.2f亿\n", 
                        financial.revenue().divide(new BigDecimal("100000000"), 2, RoundingMode.HALF_UP)));
                }
                if (financial.netProfit() != null) {
                    prompt.append(String.format("归母净利润: %.2f亿\n",
                        financial.netProfit().divide(new BigDecimal("100000000"), 2, RoundingMode.HALF_UP)));
                }
                if (financial.revenueGrowth() != null) prompt.append(String.format("营收同比: %+.1f%%\n", financial.revenueGrowth()));
                if (financial.profitGrowth() != null) prompt.append(String.format("净利润同比: %+.1f%%\n", financial.profitGrowth()));
                if (financial.roe() != null) prompt.append(String.format("ROE: %.1f%%\n", financial.roe()));
                if (financial.grossMargin() != null) prompt.append(String.format("毛利率: %.1f%%\n", financial.grossMargin()));
                prompt.append("\n");
            }
            
            if (northbound != null) {
                prompt.append("【北向资金】\n");
                if (northbound.holdRatio() != null) prompt.append(String.format("持股比例: %.2f%%\n", northbound.holdRatio()));
                if (northbound.sharesChange() != null) {
                    String direction = northbound.sharesChange().compareTo(BigDecimal.ZERO) > 0 ? "增持" : "减持";
                    prompt.append(String.format("近期变动: %s\n", direction));
                }
                prompt.append("\n");
            }
            
            prompt.append("请从以下角度进行分析：\n");
            prompt.append("1. 【公司概况】主营业务、行业地位、竞争优势\n");
            prompt.append("2. 【财务分析】盈利能力、成长性、财务健康度\n");
            prompt.append("3. 【估值分析】当前估值是否合理，与同行对比\n");
            prompt.append("4. 【风险提示】主要风险点\n");
            prompt.append("5. 【投资建议】买入/持有/观望，目标价区间\n");
            prompt.append("\n请用中文回答，简洁专业。");
            
            // 调用 AI
            String analysis = aiClient.analyze(prompt.toString());
            
            // 格式化输出
            StringBuilder result = new StringBuilder();
            result.append("📊 ").append(quote.name()).append(" (").append(code).append(") 深度分析\n");
            result.append("========================================\n\n");
            result.append(analysis);
            
            return result.toString();
            
        } catch (Exception e) {
            log.error("Deep analysis failed for {}: {}", code, e.getMessage());
            return "分析失败: " + e.getMessage();
        }
    }
    
    /**
     * 生成每日投研简报
     */
    public String generateDailyBrief(FundamentalScreener.ScreeningReport fundamentalReport,
                                      MarketActivityScreener.ActivityReport activityReport) {
        try {
            log.info("Generating daily investment brief...");
            
            StringBuilder prompt = new StringBuilder();
            prompt.append("请根据以下 A 股市场数据，生成一份专业的每日投研简报：\n\n");
            
            // 基本面变化
            prompt.append("【基本面变化】\n");
            if (!fundamentalReport.forecasts().isEmpty()) {
                prompt.append("业绩预增股:\n");
                for (var f : fundamentalReport.forecasts().stream().limit(5).toList()) {
                    prompt.append(String.format("- %s: %s", f.name(), f.type()));
                    if (f.changeMin() != null) prompt.append(String.format(", 变动%.0f%%", f.changeMin()));
                    prompt.append("\n");
                }
            }
            
            if (!fundamentalReport.turnarounds().isEmpty()) {
                prompt.append("业绩拐点:\n");
                for (var t : fundamentalReport.turnarounds().stream().limit(5).toList()) {
                    prompt.append(String.format("- %s: %s", t.name(), t.turnaroundType()));
                    if (t.profitGrowth() != null) prompt.append(String.format(", 增长%.0f%%", t.profitGrowth()));
                    prompt.append("\n");
                }
            }
            prompt.append("\n");
            
            // 资金动向
            prompt.append("【资金动向】\n");
            if (!fundamentalReport.northbound().isEmpty()) {
                prompt.append("北向资金加仓:\n");
                for (var n : fundamentalReport.northbound().stream().limit(5).toList()) {
                    prompt.append(String.format("- %s: 增持%.1f%%\n", n.name(), n.addSharesAmp()));
                }
            }
            
            if (!activityReport.institutionBuy().isEmpty()) {
                prompt.append("龙虎榜机构买入:\n");
                for (var d : activityReport.institutionBuy().stream().limit(5).toList()) {
                    prompt.append(String.format("- %s: 净买%.0f万\n", d.name(), 
                        d.netBuy() != null ? d.netBuy().divide(new BigDecimal("10000"), 0, RoundingMode.HALF_UP) : BigDecimal.ZERO));
                }
            }
            
            if (!activityReport.marginNetBuy().isEmpty()) {
                prompt.append("融资净买入:\n");
                for (var m : activityReport.marginNetBuy().stream().limit(5).toList()) {
                    prompt.append(String.format("- %s: 净买%.0f万\n", m.name(),
                        m.rzjme() != null ? m.rzjme().divide(new BigDecimal("10000"), 0, RoundingMode.HALF_UP) : BigDecimal.ZERO));
                }
            }
            prompt.append("\n");
            
            prompt.append("请生成简报，包括：\n");
            prompt.append("1. 【市场概览】今日市场整体情况\n");
            prompt.append("2. 【热点板块】哪些板块值得关注\n");
            prompt.append("3. 【精选个股】3-5只值得重点关注的股票及理由\n");
            prompt.append("4. 【风险提示】需要注意的风险\n");
            prompt.append("5. 【操作建议】短线/中线策略建议\n");
            prompt.append("\n请用中文，简洁专业，适合投资者快速阅读。");
            
            String brief = aiClient.analyze(prompt.toString());
            
            StringBuilder result = new StringBuilder();
            result.append("📰 每日投研简报\n");
            result.append("================\n\n");
            result.append(brief);
            
            return result.toString();
            
        } catch (Exception e) {
            log.error("Daily brief generation failed: {}", e.getMessage());
            return "简报生成失败: " + e.getMessage();
        }
    }
    
    public static void main(String[] args) {
        try {
            ConfigLoader config = new ConfigLoader();
            
            String aiKey = config.get("openai.api.key");
            if (aiKey == null || aiKey.isEmpty() || aiKey.startsWith("YOUR_")) {
                System.err.println("错误: 请配置 openai.api.key");
                return;
            }
            
            AStockClient stockClient = new AStockClient();
            OpenAIClient aiClient = new OpenAIClient(
                aiKey,
                config.get("openai.api.base", "https://api.openai.com/v1"),
                config.get("openai.model", "gpt-4o")
            );
            
            DeepAnalyzer analyzer = new DeepAnalyzer(stockClient, aiClient);
            
            String result;
            
            if (args.length > 0 && args[0].equals("daily")) {
                // 生成每日简报
                FundamentalScreener fundamentalScreener = new FundamentalScreener();
                MarketActivityScreener activityScreener = new MarketActivityScreener();
                
                var fundamentalReport = fundamentalScreener.generateReport(7);
                var activityReport = activityScreener.generateReport(7);
                
                result = analyzer.generateDailyBrief(fundamentalReport, activityReport);
                
            } else if (args.length > 0 && args[0].matches("\\d{6}")) {
                // 分析单只股票
                result = analyzer.analyzeStock(args[0]);
                
            } else {
                // 默认分析爱旭股份
                result = analyzer.analyzeStock("600732");
            }
            
            System.out.println(result);
            
            // 发送到 Telegram
            String botToken = config.get("telegram.bot.token");
            String chatId = config.get("telegram.chat.id");
            
            if (botToken != null && !botToken.isEmpty() && chatId != null && !chatId.isEmpty()) {
                TelegramClient telegram = new TelegramClient(botToken, chatId);
                telegram.sendMessage(result, "");
                log.info("Report sent to Telegram");
            }
            
        } catch (Exception e) {
            log.error("Deep analysis failed", e);
            e.printStackTrace();
        }
    }
}
