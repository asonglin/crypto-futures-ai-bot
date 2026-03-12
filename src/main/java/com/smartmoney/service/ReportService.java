package com.smartmoney.service;

import com.smartmoney.client.OpenAIClient;
import com.smartmoney.model.DailyReport;
import com.smartmoney.model.Transaction;
import com.smartmoney.model.Wallet;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.time.LocalDate;
import java.util.*;
import java.util.stream.Collectors;

/**
 * Service for generating daily reports
 */
public class ReportService {
    private static final Logger log = LoggerFactory.getLogger(ReportService.class);
    
    private final TransactionService transactionService;
    private final OpenAIClient openAIClient;
    
    public ReportService(TransactionService transactionService, OpenAIClient openAIClient) {
        this.transactionService = transactionService;
        this.openAIClient = openAIClient;
    }
    
    /**
     * Generate a daily report for the given wallets
     */
    public DailyReport generateDailyReport(List<Wallet> wallets, LocalDate date) 
            throws IOException, InterruptedException {
        log.info("Generating daily report for {} wallets on {}", wallets.size(), date);
        
        // Fetch all transactions
        Map<Wallet, List<Transaction>> txByWallet = 
            transactionService.getTransactionsForWallets(wallets, date);
        
        // Count total transactions
        int totalTx = txByWallet.values().stream()
            .mapToInt(List::size)
            .sum();
        
        log.info("Total transactions found: {}", totalTx);
        
        // Generate AI analysis if there are transactions
        String aiAnalysis = "今日无交易活动。";
        List<String> highlights = new ArrayList<>();
        
        if (totalTx > 0) {
            String summary = transactionService.generateTransactionSummary(txByWallet);
            String prompt = OpenAIClient.buildAnalysisPrompt(summary);
            
            log.info("Calling OpenAI for analysis...");
            aiAnalysis = openAIClient.analyze(prompt);
            
            // Extract highlights (simple heuristic: large transactions)
            highlights = extractHighlights(txByWallet);
        }
        
        // Convert to string-keyed map for report
        Map<String, List<Transaction>> txByLabel = txByWallet.entrySet().stream()
            .collect(Collectors.toMap(
                e -> e.getKey().label(),
                Map.Entry::getValue,
                (a, b) -> a,
                LinkedHashMap::new
            ));
        
        return new DailyReport(date, txByLabel, aiAnalysis, totalTx, highlights);
    }
    
    /**
     * Extract notable transactions as highlights
     */
    private List<String> extractHighlights(Map<Wallet, List<Transaction>> txByWallet) {
        List<String> highlights = new ArrayList<>();
        
        txByWallet.forEach((wallet, transactions) -> {
            for (Transaction tx : transactions) {
                // Highlight large ETH transactions (> 1 ETH)
                if (!tx.isTokenTransfer() && tx.value() != null && 
                    tx.value().doubleValue() > 1.0) {
                    highlights.add(String.format("%s: %s %.4f ETH", 
                        wallet.label(),
                        tx.type() == Transaction.TransactionType.IN ? "收到" : "发送",
                        tx.value()));
                }
                
                // Highlight large token transfers (just note them)
                if (tx.isTokenTransfer() && tx.tokenAmount() != null &&
                    tx.tokenAmount().doubleValue() > 10000) {
                    highlights.add(String.format("%s: %s %s %s",
                        wallet.label(),
                        tx.type() == Transaction.TransactionType.IN ? "收到" : "发送",
                        tx.tokenAmount().toPlainString(),
                        tx.tokenSymbol()));
                }
            }
        });
        
        return highlights.stream().limit(10).toList();
    }
}
