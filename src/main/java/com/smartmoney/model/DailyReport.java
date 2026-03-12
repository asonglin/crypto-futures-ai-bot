package com.smartmoney.model;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/**
 * Daily analysis report
 */
public record DailyReport(
    LocalDate date,
    Map<String, List<Transaction>> transactionsByWallet,
    String aiAnalysis,
    int totalTransactions,
    List<String> highlights
) {
    public String toMarkdown() {
        StringBuilder sb = new StringBuilder();
        sb.append("# 聪明钱日报 - ").append(date).append("\n\n");
        
        sb.append("## 📊 概览\n");
        sb.append("- 监控钱包数: ").append(transactionsByWallet.size()).append("\n");
        sb.append("- 今日交易数: ").append(totalTransactions).append("\n\n");
        
        if (highlights != null && !highlights.isEmpty()) {
            sb.append("## 🔥 重点关注\n");
            for (String h : highlights) {
                sb.append("- ").append(h).append("\n");
            }
            sb.append("\n");
        }
        
        sb.append("## 🤖 AI 分析\n");
        sb.append(aiAnalysis != null ? aiAnalysis : "暂无分析").append("\n\n");
        
        sb.append("## 📝 交易详情\n");
        transactionsByWallet.forEach((wallet, txs) -> {
            sb.append("### ").append(wallet).append("\n");
            if (txs.isEmpty()) {
                sb.append("今日无交易\n\n");
            } else {
                for (Transaction tx : txs) {
                    sb.append("- ").append(tx.getSummary())
                      .append(" | ").append(tx.timestamp())
                      .append(" | [tx](https://etherscan.io/tx/").append(tx.hash()).append(")\n");
                }
                sb.append("\n");
            }
        });
        
        return sb.toString();
    }
}
