package com.smartmoney.analysis;

import com.smartmoney.model.Transaction;
import com.smartmoney.model.Wallet;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.*;

/**
 * Analyzes wallet accumulation/distribution patterns
 */
public class AccumulationAnalyzer {
    
    /**
     * Analyze net flow for a wallet's transactions
     */
    public WalletFlow analyzeWalletFlow(Wallet wallet, List<Transaction> transactions) {
        Map<String, TokenFlow> tokenFlows = new HashMap<>();
        BigDecimal ethInflow = BigDecimal.ZERO;
        BigDecimal ethOutflow = BigDecimal.ZERO;
        
        for (Transaction tx : transactions) {
            if (tx.isTokenTransfer()) {
                // Token transfer
                String symbol = tx.tokenSymbol() != null ? tx.tokenSymbol() : "UNKNOWN";
                TokenFlow flow = tokenFlows.computeIfAbsent(symbol, s -> new TokenFlow(s));
                
                if (tx.type() == Transaction.TransactionType.IN) {
                    flow.addInflow(tx.tokenAmount());
                } else {
                    flow.addOutflow(tx.tokenAmount());
                }
            } else {
                // ETH transfer
                if (tx.value() != null) {
                    if (tx.type() == Transaction.TransactionType.IN) {
                        ethInflow = ethInflow.add(tx.value());
                    } else {
                        ethOutflow = ethOutflow.add(tx.value());
                    }
                }
            }
        }
        
        BigDecimal ethNet = ethInflow.subtract(ethOutflow);
        
        return new WalletFlow(
            wallet,
            ethInflow,
            ethOutflow,
            ethNet,
            new ArrayList<>(tokenFlows.values()),
            transactions.size()
        );
    }
    
    /**
     * Determine overall market stance from multiple wallets
     */
    public MarketStance analyzeMarketStance(List<WalletFlow> flows) {
        int accumulating = 0;
        int distributing = 0;
        int neutral = 0;
        
        Set<String> tokensBeingBought = new HashSet<>();
        Set<String> tokensBeingSold = new HashSet<>();
        
        for (WalletFlow flow : flows) {
            // Check ETH stance
            double ethNet = flow.ethNetFlow().doubleValue();
            if (ethNet > 0.1) accumulating++;
            else if (ethNet < -0.1) distributing++;
            else neutral++;
            
            // Track token movements
            for (TokenFlow tf : flow.tokenFlows()) {
                if (tf.netFlow().doubleValue() > 0) {
                    tokensBeingBought.add(tf.symbol());
                } else if (tf.netFlow().doubleValue() < 0) {
                    tokensBeingSold.add(tf.symbol());
                }
            }
        }
        
        String stance;
        if (accumulating > distributing * 2) {
            stance = "强烈囤积";
        } else if (accumulating > distributing) {
            stance = "偏向囤积";
        } else if (distributing > accumulating * 2) {
            stance = "强烈出货";
        } else if (distributing > accumulating) {
            stance = "偏向出货";
        } else {
            stance = "中性观望";
        }
        
        return new MarketStance(
            stance,
            accumulating,
            distributing,
            neutral,
            new ArrayList<>(tokensBeingBought),
            new ArrayList<>(tokensBeingSold)
        );
    }
    
    /**
     * Token flow tracking
     */
    public static class TokenFlow {
        private final String symbol;
        private BigDecimal inflow = BigDecimal.ZERO;
        private BigDecimal outflow = BigDecimal.ZERO;
        
        public TokenFlow(String symbol) {
            this.symbol = symbol;
        }
        
        public void addInflow(BigDecimal amount) {
            if (amount != null) {
                inflow = inflow.add(amount);
            }
        }
        
        public void addOutflow(BigDecimal amount) {
            if (amount != null) {
                outflow = outflow.add(amount);
            }
        }
        
        public String symbol() { return symbol; }
        public BigDecimal inflow() { return inflow; }
        public BigDecimal outflow() { return outflow; }
        public BigDecimal netFlow() { return inflow.subtract(outflow); }
        
        public String action() {
            double net = netFlow().doubleValue();
            if (net > 0) return "买入";
            if (net < 0) return "卖出";
            return "持平";
        }
    }
    
    public record WalletFlow(
        Wallet wallet,
        BigDecimal ethInflow,
        BigDecimal ethOutflow,
        BigDecimal ethNetFlow,
        List<TokenFlow> tokenFlows,
        int transactionCount
    ) {
        public String stance() {
            double net = ethNetFlow.doubleValue();
            if (net > 1) return "📈 大量流入";
            if (net > 0.1) return "📈 流入";
            if (net < -1) return "📉 大量流出";
            if (net < -0.1) return "📉 流出";
            return "➡️ 持平";
        }
    }
    
    public record MarketStance(
        String overall,
        int accumulatingCount,
        int distributingCount,
        int neutralCount,
        List<String> tokensBought,
        List<String> tokensSold
    ) {
        public String emoji() {
            return switch (overall) {
                case "强烈囤积" -> "🟢🟢";
                case "偏向囤积" -> "🟢";
                case "强烈出货" -> "🔴🔴";
                case "偏向出货" -> "🔴";
                default -> "⚪";
            };
        }
    }
}
