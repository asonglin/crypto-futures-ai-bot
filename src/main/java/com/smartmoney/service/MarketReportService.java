package com.smartmoney.service;

import com.smartmoney.analysis.AccumulationAnalyzer;
import com.smartmoney.analysis.AccumulationAnalyzer.*;
import com.smartmoney.client.OpenAIClient;
import com.smartmoney.client.SentimentClient;
import com.smartmoney.client.SentimentClient.*;
import com.smartmoney.model.Transaction;
import com.smartmoney.model.Wallet;
import com.smartmoney.monitor.ArbitrageMonitor;
import com.smartmoney.monitor.ArbitrageMonitor.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.time.LocalDate;
import java.util.*;

/**
 * Comprehensive market report service
 */
public class MarketReportService {
    private static final Logger log = LoggerFactory.getLogger(MarketReportService.class);
    
    private final TransactionService transactionService;
    private final SentimentClient sentimentClient;
    private final ArbitrageMonitor arbitrageMonitor;
    private final AccumulationAnalyzer accumulationAnalyzer;
    private final OpenAIClient openAIClient;
    
    public MarketReportService(
            TransactionService transactionService,
            SentimentClient sentimentClient,
            ArbitrageMonitor arbitrageMonitor,
            OpenAIClient openAIClient) {
        this.transactionService = transactionService;
        this.sentimentClient = sentimentClient;
        this.arbitrageMonitor = arbitrageMonitor;
        this.accumulationAnalyzer = new AccumulationAnalyzer();
        this.openAIClient = openAIClient;
    }
    
    /**
     * Generate comprehensive market report
     */
    public MarketReport generateReport(List<Wallet> wallets, LocalDate date) 
            throws IOException, InterruptedException {
        log.info("Generating comprehensive market report for {}", date);
        
        // 1. Fetch wallet transactions
        Map<Wallet, List<Transaction>> txByWallet = 
            transactionService.getTransactionsForWallets(wallets, date);
        
        // 2. Analyze accumulation patterns
        List<WalletFlow> walletFlows = new ArrayList<>();
        for (var entry : txByWallet.entrySet()) {
            WalletFlow flow = accumulationAnalyzer.analyzeWalletFlow(entry.getKey(), entry.getValue());
            walletFlows.add(flow);
        }
        MarketStance marketStance = accumulationAnalyzer.analyzeMarketStance(walletFlows);
        
        // 3. Get market sentiment
        FearGreedIndex fearGreed = null;
        GlobalMarketData globalData = null;
        TrendingCoins trending = null;
        try {
            fearGreed = sentimentClient.getFearGreedIndex();
            log.info("Fear & Greed Index: {} ({})", fearGreed.value(), fearGreed.classification());
        } catch (Exception e) {
            log.warn("Failed to get Fear & Greed: {}", e.getMessage());
        }
        
        try {
            globalData = sentimentClient.getGlobalMarketData();
            log.info("Total Market Cap: {}", globalData.formatMarketCap());
        } catch (Exception e) {
            log.warn("Failed to get global data: {}", e.getMessage());
        }
        
        try {
            trending = sentimentClient.getTrendingCoins();
            log.info("Trending: {}", Arrays.toString(trending.symbols()));
        } catch (Exception e) {
            log.warn("Failed to get trending: {}", e.getMessage());
        }
        
        // 4. Get arbitrage opportunities
        ArbitrageReport arbitrage = null;
        try {
            arbitrage = arbitrageMonitor.generateReport();
            log.info("Found {} arbitrage opportunities", arbitrage.opportunities().size());
        } catch (Exception e) {
            log.warn("Failed to get arbitrage data: {}", e.getMessage());
        }
        
        // 5. Generate AI analysis
        String aiAnalysis = generateAIAnalysis(walletFlows, marketStance, fearGreed, arbitrage);
        
        return new MarketReport(
            date,
            walletFlows,
            marketStance,
            fearGreed,
            globalData,
            trending,
            arbitrage,
            aiAnalysis
        );
    }
    
    private String generateAIAnalysis(
            List<WalletFlow> flows,
            MarketStance stance,
            FearGreedIndex fearGreed,
            ArbitrageReport arbitrage) {
        
        StringBuilder prompt = new StringBuilder();
        prompt.append("基于以下数据，给出简洁的市场分析和操作建议：\n\n");
        
        // Wallet flows
        prompt.append("## 聪明钱动向\n");
        prompt.append("整体判断: ").append(stance.overall()).append("\n");
        prompt.append("- 囤积钱包: ").append(stance.accumulatingCount()).append("\n");
        prompt.append("- 出货钱包: ").append(stance.distributingCount()).append("\n");
        if (!stance.tokensBought().isEmpty()) {
            prompt.append("- 正在买入的代币: ").append(String.join(", ", stance.tokensBought())).append("\n");
        }
        if (!stance.tokensSold().isEmpty()) {
            prompt.append("- 正在卖出的代币: ").append(String.join(", ", stance.tokensSold())).append("\n");
        }
        prompt.append("\n");
        
        // Fear & Greed
        if (fearGreed != null) {
            prompt.append("## 市场情绪\n");
            prompt.append("Fear & Greed Index: ").append(fearGreed.value())
                  .append(" (").append(fearGreed.classification()).append(")\n\n");
        }
        
        // Arbitrage
        if (arbitrage != null && arbitrage.hasOpportunities()) {
            prompt.append("## 套利机会\n");
            prompt.append(arbitrage.marketSentiment()).append("\n");
            for (String opp : arbitrage.opportunities()) {
                prompt.append("- ").append(opp).append("\n");
            }
            prompt.append("\n");
        }
        
        prompt.append("请分析：\n");
        prompt.append("1. 聪明钱在做什么？说明了什么？\n");
        prompt.append("2. 当前市场处于什么阶段？\n");
        prompt.append("3. 有什么值得关注的机会或风险？\n");
        prompt.append("4. 简短的操作建议\n");
        
        try {
            return openAIClient.analyze(prompt.toString());
        } catch (Exception e) {
            log.error("AI analysis failed: {}", e.getMessage());
            return "AI 分析暂时不可用";
        }
    }
    
    public record MarketReport(
        LocalDate date,
        List<WalletFlow> walletFlows,
        MarketStance marketStance,
        FearGreedIndex fearGreed,
        GlobalMarketData globalData,
        TrendingCoins trending,
        ArbitrageReport arbitrage,
        String aiAnalysis
    ) {
        public int totalTransactions() {
            return walletFlows.stream().mapToInt(WalletFlow::transactionCount).sum();
        }
        
        public String toMarkdown() {
            StringBuilder sb = new StringBuilder();
            sb.append("# 📊 市场分析报告 - ").append(date).append("\n\n");
            
            // Global Data
            if (globalData != null) {
                sb.append("## 🌍 市场概况\n");
                sb.append("- 总市值: $").append(globalData.formatMarketCap()).append("\n");
                sb.append("- 24h成交量: $").append(globalData.formatVolume()).append("\n");
                sb.append("- BTC占比: ").append(String.format("%.1f%%", globalData.btcDominance())).append("\n");
                sb.append("- 24h涨跌: ").append(String.format("%.2f%%", globalData.marketCapChange24h())).append("\n\n");
            }
            
            // Fear & Greed
            if (fearGreed != null) {
                sb.append("## ").append(fearGreed.emoji()).append(" 市场情绪\n");
                sb.append("Fear & Greed Index: **").append(fearGreed.value()).append("** (")
                  .append(fearGreed.classification()).append(")\n");
                sb.append(fearGreed.signal()).append("\n\n");
            }
            
            // Trending
            if (trending != null && trending.symbols().length > 0) {
                sb.append("## 🔥 热门代币\n");
                sb.append(String.join(", ", trending.symbols())).append("\n\n");
            }
            
            // Smart Money
            sb.append("## 🐋 聪明钱动向\n");
            sb.append("整体判断: ").append(marketStance.emoji()).append(" **").append(marketStance.overall()).append("**\n\n");
            
            for (WalletFlow flow : walletFlows) {
                sb.append("### ").append(flow.wallet().label()).append("\n");
                sb.append("- 交易数: ").append(flow.transactionCount()).append("\n");
                sb.append("- ETH流向: ").append(flow.stance()).append(" (净流入 ")
                  .append(flow.ethNetFlow().toPlainString()).append(" ETH)\n");
                
                if (!flow.tokenFlows().isEmpty()) {
                    sb.append("- 代币操作:\n");
                    for (var tf : flow.tokenFlows().stream().limit(5).toList()) {
                        sb.append("  - ").append(tf.symbol()).append(": ")
                          .append(tf.action()).append(" ").append(tf.netFlow().abs().toPlainString()).append("\n");
                    }
                }
                sb.append("\n");
            }
            
            // Arbitrage
            if (arbitrage != null) {
                sb.append("## 💰 套利机会\n");
                sb.append(arbitrage.marketSentiment()).append("\n\n");
                if (arbitrage.hasOpportunities()) {
                    for (String opp : arbitrage.opportunities()) {
                        sb.append(opp).append("\n");
                    }
                } else {
                    sb.append("暂无显著套利机会\n");
                }
                sb.append("\n");
            }
            
            // AI Analysis
            sb.append("## 🤖 AI 分析\n");
            sb.append(aiAnalysis).append("\n");
            
            return sb.toString();
        }
        
        public String toTelegram() {
            StringBuilder sb = new StringBuilder();
            sb.append("📊 市场分析报告 - ").append(date).append("\n\n");
            
            // Fear & Greed
            if (fearGreed != null) {
                sb.append(fearGreed.emoji()).append(" 市场情绪: ")
                  .append(fearGreed.value()).append(" (").append(fearGreed.classification()).append(")\n\n");
            }
            
            // Global
            if (globalData != null) {
                sb.append("🌍 市场概况\n");
                sb.append("• 市值: $").append(globalData.formatMarketCap());
                sb.append(" (").append(String.format("%+.2f%%", globalData.marketCapChange24h())).append(")\n");
                sb.append("• BTC占比: ").append(String.format("%.1f%%", globalData.btcDominance())).append("\n\n");
            }
            
            // Smart Money Summary
            sb.append("🐋 聪明钱: ").append(marketStance.emoji()).append(" ").append(marketStance.overall()).append("\n");
            sb.append("• 囤积: ").append(marketStance.accumulatingCount());
            sb.append(" | 出货: ").append(marketStance.distributingCount());
            sb.append(" | 观望: ").append(marketStance.neutralCount()).append("\n\n");
            
            // Wallet details
            sb.append("📝 钱包详情\n");
            for (WalletFlow flow : walletFlows) {
                sb.append("• ").append(flow.wallet().label()).append(": ");
                sb.append(flow.stance()).append(" (").append(flow.transactionCount()).append("笔)\n");
            }
            sb.append("\n");
            
            // Arbitrage
            if (arbitrage != null && arbitrage.hasOpportunities()) {
                sb.append("💰 套利机会\n");
                for (String opp : arbitrage.opportunities().stream().limit(5).toList()) {
                    sb.append(opp).append("\n");
                }
                sb.append("\n");
            }
            
            // AI Analysis (truncated)
            sb.append("🤖 AI 分析\n");
            String analysis = aiAnalysis;
            if (analysis.length() > 1000) {
                analysis = analysis.substring(0, 1000) + "...";
            }
            sb.append(analysis);
            
            return sb.toString();
        }
    }
}
