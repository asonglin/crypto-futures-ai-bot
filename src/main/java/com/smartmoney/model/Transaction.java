package com.smartmoney.model;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * Represents an on-chain transaction
 */
public record Transaction(
    String hash,
    String from,
    String to,
    BigDecimal value,          // ETH value
    String contractAddress,     // null for ETH transfers
    String tokenSymbol,         // null for ETH transfers
    BigDecimal tokenAmount,     // null for ETH transfers
    String methodName,          // decoded method name if available
    Instant timestamp,
    long blockNumber,
    String walletAddress,       // the tracked wallet
    TransactionType type        // IN or OUT relative to tracked wallet
) {
    public enum TransactionType {
        IN, OUT
    }
    
    public boolean isTokenTransfer() {
        return contractAddress != null && !contractAddress.isEmpty();
    }
    
    public String getSummary() {
        if (isTokenTransfer()) {
            return String.format("%s %s %s", 
                type == TransactionType.IN ? "Received" : "Sent",
                tokenAmount != null ? tokenAmount.toPlainString() : "?",
                tokenSymbol != null ? tokenSymbol : "tokens");
        } else {
            return String.format("%s %s ETH",
                type == TransactionType.IN ? "Received" : "Sent",
                value != null ? value.toPlainString() : "0");
        }
    }
}
