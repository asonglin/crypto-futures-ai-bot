package com.smartmoney;

import com.smartmoney.client.*;
import com.smartmoney.model.Wallet;
import com.smartmoney.monitor.ArbitrageMonitor;
import com.smartmoney.service.*;
import com.smartmoney.service.MarketReportService.MarketReport;
import com.smartmoney.util.ConfigLoader;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;

/**
 * Smart Money Tracker - Main Application
 * 
 * Features:
 * - Track smart money wallet transactions
 * - Analyze accumulation/distribution patterns
 * - Monitor market sentiment (Fear & Greed)
 * - Scan arbitrage opportunities (funding rates, spreads)
 * - AI-powered analysis
 * 
 * Usage:
 *   java -jar smart-money-tracker.jar              # Today's report
 *   java -jar smart-money-tracker.jar 2026-01-31   # Specific date
 *   java -jar smart-money-tracker.jar --help       # Show help
 */
public class Application {
    private static final Logger log = LoggerFactory.getLogger(Application.class);
    
    public static void main(String[] args) {
        try {
            if (args.length > 0 && args[0].equals("--help")) {
                printHelp();
                return;
            }
            
            // Load configuration
            ConfigLoader config = new ConfigLoader();
            
            // Parse date argument
            LocalDate targetDate = LocalDate.now();
            if (args.length > 0 && !args[0].startsWith("-")) {
                targetDate = LocalDate.parse(args[0], DateTimeFormatter.ISO_LOCAL_DATE);
            }
            
            log.info("Smart Money Tracker v2.0 starting...");
            log.info("Target date: {}", targetDate);
            
            // Initialize clients
            EtherscanClient etherscanClient = new EtherscanClient(
                config.getRequired("etherscan.api.key"),
                config.get("etherscan.api.base", "https://api.etherscan.io/api")
            );
            
            OpenAIClient openAIClient = new OpenAIClient(
                config.getRequired("openai.api.key"),
                config.get("openai.api.base", "https://api.openai.com/v1"),
                config.get("openai.model", "gpt-4o")
            );
            
            BinanceClient binanceClient = new BinanceClient();
            SentimentClient sentimentClient = new SentimentClient();
            
            // Initialize services
            TransactionService transactionService = new TransactionService(etherscanClient);
            ArbitrageMonitor arbitrageMonitor = new ArbitrageMonitor(binanceClient);
            
            MarketReportService marketReportService = new MarketReportService(
                transactionService,
                sentimentClient,
                arbitrageMonitor,
                openAIClient
            );
            
            NotificationService notificationService = new NotificationService(
                config.get("feishu.webhook.url"),
                config.get("telegram.bot.token"),
                config.get("telegram.chat.id")
            );
            
            // Load wallets
            List<Wallet> wallets = config.getTrackedWallets();
            
            // Also try to load from wallets.csv if exists
            Path walletsFile = Path.of("wallets.csv");
            if (Files.exists(walletsFile)) {
                wallets = config.loadWalletsFromFile(walletsFile);
                log.info("Loaded {} wallets from wallets.csv", wallets.size());
            }
            
            if (wallets.isEmpty()) {
                log.error("No wallets configured! Add wallets to application.properties or wallets.csv");
                System.exit(1);
            }
            
            log.info("Tracking {} wallets", wallets.size());
            for (Wallet w : wallets) {
                log.info("  - {} ({})", w.label(), w.address());
            }
            
            // Generate comprehensive report
            MarketReport report = marketReportService.generateReport(wallets, targetDate);
            
            // Console output
            System.out.println("\n" + "=".repeat(60));
            System.out.println(report.toMarkdown());
            System.out.println("=".repeat(60) + "\n");
            
            // Save to file
            Path outputDir = Path.of("reports");
            Files.createDirectories(outputDir);
            Path outputFile = outputDir.resolve("market-report-" + targetDate + ".md");
            Files.writeString(outputFile, report.toMarkdown());
            log.info("Report saved to: {}", outputFile);
            
            // Send to Telegram
            if (config.get("telegram.bot.token") != null && 
                !config.get("telegram.bot.token").isEmpty()) {
                try {
                    TelegramClient telegram = new TelegramClient(
                        config.get("telegram.bot.token"),
                        config.get("telegram.chat.id")
                    );
                    telegram.sendMessage(report.toTelegram(), "");
                    log.info("Report sent to Telegram");
                } catch (Exception e) {
                    log.error("Failed to send Telegram: {}", e.getMessage());
                }
            }
            
            // Send to Feishu if configured
            if (config.get("feishu.webhook.url") != null && 
                !config.get("feishu.webhook.url").isEmpty()) {
                notificationService.sendToFeishu(null); // TODO: adapt for new report
            }
            
            log.info("Done!");
            
        } catch (IllegalStateException e) {
            log.error("Configuration error: {}", e.getMessage());
            System.err.println("\n⚠️  " + e.getMessage());
            System.err.println("Please check your application.properties or set environment variables.");
            System.exit(1);
        } catch (Exception e) {
            log.error("Fatal error", e);
            e.printStackTrace();
            System.exit(1);
        }
    }
    
    private static void printHelp() {
        System.out.println("""
            Smart Money Tracker v2.0 - 聪明钱监控 + 市场分析
            
            Usage:
              java -jar smart-money-tracker.jar              # 生成今天的报告
              java -jar smart-money-tracker.jar 2026-01-31   # 生成指定日期的报告
              java -jar smart-money-tracker.jar --help       # 显示帮助
            
            Features:
              📊 聪明钱追踪 - 监控大户钱包的买入/卖出动向
              📈 囤币分析 - 判断市场是在囤货还是出货
              😱 情绪指标 - Fear & Greed Index, 热门代币
              💰 套利监控 - 资金费率, 期现价差
              🤖 AI 分析 - 综合分析 + 操作建议
            
            Configuration:
              配置文件: application.properties
              或环境变量:
                - ETHERSCAN_API_KEY
                - OPENAI_API_KEY
                - TELEGRAM_BOT_TOKEN
                - TELEGRAM_CHAT_ID
            
            Wallets:
              编辑 wallets.csv，格式:
                地址,标签,备注
                0x123...,Vitalik,Ethereum co-founder
            
            Output:
              - 控制台
              - reports/market-report-YYYY-MM-DD.md
              - Telegram (如果配置了)
            """);
    }
}
