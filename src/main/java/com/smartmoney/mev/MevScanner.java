package com.smartmoney.mev;

import com.smartmoney.client.TelegramClient;
import com.smartmoney.util.ConfigLoader;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.List;

/**
 * MEV 机会扫描器
 * 
 * Usage:
 *   在 IDEA 中运行此类
 *   或 java -cp ... com.smartmoney.mev.MevScanner [mode]
 * 
 * Modes:
 *   liquidation - 清算机会
 *   arbitrage   - 套利机会
 *   all         - 全部
 */
public class MevScanner {
    private static final Logger log = LoggerFactory.getLogger(MevScanner.class);
    
    public static void main(String[] args) {
        try {
            ConfigLoader config = new ConfigLoader();
            String mode = args.length > 0 ? args[0] : "all";
            
            StringBuilder report = new StringBuilder();
            report.append("🤖 MEV 机会扫描\n");
            report.append("==================\n\n");
            
            // 清算机会
            if (mode.equals("all") || mode.equals("liquidation")) {
                log.info("Scanning liquidation opportunities...");
                
                String rpcUrl = config.get("ethereum.rpc.url", 
                    "https://eth-mainnet.g.alchemy.com/v2/demo");
                
                LiquidationBot liquidationBot = new LiquidationBot(rpcUrl);
                var liquidations = liquidationBot.scanAavePositions();
                
                report.append(liquidationBot.generateReport(liquidations));
                report.append("\n");
            }
            
            // 套利机会
            if (mode.equals("all") || mode.equals("arbitrage")) {
                log.info("Scanning arbitrage opportunities...");
                
                ArbitrageBot arbitrageBot = new ArbitrageBot();
                var arbitrages = arbitrageBot.scanTwoPointArbitrage();
                
                report.append(arbitrageBot.generateReport(arbitrages));
                report.append("\n");
            }
            
            // 汇总建议
            report.append("\n");
            report.append("📚 MEV 入门建议\n");
            report.append("================\n");
            report.append("1. 先学习，不要急着投钱\n");
            report.append("2. 从测试网开始练习\n");
            report.append("3. 学习 Flashbots 保护交易\n");
            report.append("4. 清算比套利竞争小，适合入门\n");
            report.append("5. 考虑长尾机会（小币种、新协议）\n\n");
            report.append("🔗 学习资源:\n");
            report.append("- flashbots.net\n");
            report.append("- github.com/flashbots/mev-job-board\n");
            report.append("- eigenphi.io (MEV 数据分析)\n");
            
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
            
            log.info("MEV scan complete!");
            
        } catch (Exception e) {
            log.error("MEV scan failed", e);
            e.printStackTrace();
        }
    }
}
