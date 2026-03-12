package com.smartmoney;

import com.smartmoney.client.*;
import com.smartmoney.monitor.*;
import com.smartmoney.monitor.FundingArbitrageMonitor.ArbitrageReport;
import com.smartmoney.monitor.NewTokenMonitor.NewToken;
import com.smartmoney.monitor.WhaleAlertMonitor.WhaleAlert;
import com.smartmoney.util.ConfigLoader;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.List;

/**
 * 机会扫描器 - 独立运行，扫描各类赚钱机会
 * 
 * Usage:
 *   java -cp smart-money-tracker.jar com.smartmoney.OpportunityScanner [mode]
 * 
 * Modes:
 *   funding  - 资金费率套利机会
 *   whale    - 巨鲸转账监控
 *   newtoken - 新币监控
 *   all      - 全部扫描
 */
public class OpportunityScanner {
    private static final Logger log = LoggerFactory.getLogger(OpportunityScanner.class);
    
    public static void main(String[] args) {
        try {
            ConfigLoader config = new ConfigLoader();
            String mode = args.length > 0 ? args[0] : "all";
            
            StringBuilder report = new StringBuilder();
            report.append("🔍 机会扫描报告\n");
            report.append("================\n\n");
            
            // 资金费率套利
            if (mode.equals("all") || mode.equals("funding")) {
                log.info("Scanning funding rate opportunities...");
                BinanceClient binance = new BinanceClient();
                FundingArbitrageMonitor fundingMonitor = new FundingArbitrageMonitor(binance);
                
                ArbitrageReport fundingReport = fundingMonitor.generateReport();
                report.append(fundingReport.toTelegram()).append("\n\n");
            }
            
            // 巨鲸监控
            if (mode.equals("all") || mode.equals("whale")) {
                log.info("Scanning whale transfers...");
                String etherscanKey = config.get("etherscan.api.key");
                if (etherscanKey != null && !etherscanKey.startsWith("YOUR_")) {
                    WhaleAlertMonitor whaleMonitor = new WhaleAlertMonitor(etherscanKey);
                    List<WhaleAlert> alerts = whaleMonitor.getRecentLargeTransfers(100);
                    
                    if (!alerts.isEmpty()) {
                        report.append("🐋 巨鲸动向\n");
                        for (WhaleAlert alert : alerts.stream().limit(5).toList()) {
                            report.append(alert.toTelegram()).append("\n\n");
                        }
                    } else {
                        report.append("🐋 巨鲸动向: 暂无大额转账\n\n");
                    }
                }
            }
            
            // 新币监控
            if (mode.equals("all") || mode.equals("newtoken")) {
                log.info("Scanning new tokens...");
                NewTokenMonitor newTokenMonitor = new NewTokenMonitor();
                List<NewToken> newTokens = newTokenMonitor.getNewTokens("ethereum");
                
                if (!newTokens.isEmpty()) {
                    report.append("🆕 新币上线 (ETH)\n");
                    for (NewToken token : newTokens.stream().limit(5).toList()) {
                        if (!token.isHighRisk()) {
                            report.append(token.toTelegram()).append("\n\n");
                        }
                    }
                } else {
                    report.append("🆕 新币: 暂无符合条件的新币\n\n");
                }
            }
            
            // 输出到控制台
            System.out.println(report);
            
            // 发送到 Telegram
            String botToken = config.get("telegram.bot.token");
            String chatId = config.get("telegram.chat.id");
            
            if (botToken != null && !botToken.isEmpty() && chatId != null && !chatId.isEmpty()) {
                TelegramClient telegram = new TelegramClient(botToken, chatId);
                telegram.sendMessage(report.toString(), "");
                log.info("Report sent to Telegram");
            }
            
            log.info("Scan complete!");
            
        } catch (Exception e) {
            log.error("Scan failed", e);
            e.printStackTrace();
        }
    }
}
