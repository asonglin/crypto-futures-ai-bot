package com.smartmoney.service;

import com.smartmoney.client.EtherscanClient;
import com.smartmoney.model.Transaction;
import com.smartmoney.model.Wallet;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.*;

/**
 * Service for fetching and aggregating transaction data
 */
public class TransactionService {
    private static final Logger log = LoggerFactory.getLogger(TransactionService.class);
    
    private final EtherscanClient etherscanClient;
    
    public TransactionService(EtherscanClient etherscanClient) {
        this.etherscanClient = etherscanClient;
    }
    
    /**
     * Fetch all transactions for a wallet within recent blocks
     */
    public List<Transaction> getTransactionsForWallet(Wallet wallet, LocalDate date) 
            throws IOException, InterruptedException {
        // Get current block and go back ~7200 blocks (roughly 1 day at 12s/block)
        long currentBlock = etherscanClient.getCurrentBlockNumber();
        long blocksPerDay = 7200;
        long startBlock = currentBlock - blocksPerDay;
        long endBlock = currentBlock;
        
        log.info("Fetching transactions for {} from block {} to {} (latest)", 
            wallet.label(), startBlock, endBlock);
        
        // Fetch both normal and token transactions
        List<Transaction> allTx = new ArrayList<>();
        
        List<Transaction> normalTx = etherscanClient.getNormalTransactions(
            wallet.address(), startBlock, endBlock);
        allTx.addAll(normalTx);
        log.debug("Found {} normal transactions", normalTx.size());
        
        List<Transaction> tokenTx = etherscanClient.getTokenTransfers(
            wallet.address(), startBlock, endBlock);
        allTx.addAll(tokenTx);
        log.debug("Found {} token transfers", tokenTx.size());
        
        // Sort by timestamp descending
        allTx.sort(Comparator.comparing(Transaction::timestamp).reversed());
        
        return allTx;
    }
    
    /**
     * Fetch transactions for all wallets
     */
    public Map<Wallet, List<Transaction>> getTransactionsForWallets(List<Wallet> wallets, LocalDate date) 
            throws IOException, InterruptedException {
        Map<Wallet, List<Transaction>> result = new LinkedHashMap<>();
        
        for (Wallet wallet : wallets) {
            try {
                List<Transaction> txs = getTransactionsForWallet(wallet, date);
                result.put(wallet, txs);
                log.info("Wallet {}: {} transactions", wallet.label(), txs.size());
            } catch (Exception e) {
                log.error("Failed to fetch transactions for {}: {}", wallet.label(), e.getMessage());
                result.put(wallet, List.of());
            }
        }
        
        return result;
    }
    
    /**
     * Generate a text summary of transactions for AI analysis
     */
    public String generateTransactionSummary(Map<Wallet, List<Transaction>> transactionsByWallet) {
        StringBuilder sb = new StringBuilder();
        
        transactionsByWallet.forEach((wallet, transactions) -> {
            sb.append("## 钱包: ").append(wallet.label());
            if (wallet.notes() != null) {
                sb.append(" (").append(wallet.notes()).append(")");
            }
            sb.append("\n");
            sb.append("地址: ").append(wallet.address()).append("\n\n");
            
            if (transactions.isEmpty()) {
                sb.append("今日无交易\n\n");
                return;
            }
            
            // Group by type
            List<Transaction> inbound = transactions.stream()
                .filter(tx -> tx.type() == Transaction.TransactionType.IN)
                .toList();
            List<Transaction> outbound = transactions.stream()
                .filter(tx -> tx.type() == Transaction.TransactionType.OUT)
                .toList();
            
            if (!inbound.isEmpty()) {
                sb.append("### 收入 (").append(inbound.size()).append("笔)\n");
                for (Transaction tx : inbound) {
                    sb.append(formatTransaction(tx)).append("\n");
                }
                sb.append("\n");
            }
            
            if (!outbound.isEmpty()) {
                sb.append("### 支出 (").append(outbound.size()).append("笔)\n");
                for (Transaction tx : outbound) {
                    sb.append(formatTransaction(tx)).append("\n");
                }
                sb.append("\n");
            }
        });
        
        return sb.toString();
    }
    
    private String formatTransaction(Transaction tx) {
        StringBuilder sb = new StringBuilder("- ");
        
        if (tx.isTokenTransfer()) {
            sb.append(tx.tokenAmount()).append(" ").append(tx.tokenSymbol());
        } else {
            sb.append(tx.value()).append(" ETH");
        }
        
        if (tx.methodName() != null) {
            sb.append(" (").append(tx.methodName()).append(")");
        }
        
        sb.append(" @ ").append(tx.timestamp());
        
        return sb.toString();
    }
}
