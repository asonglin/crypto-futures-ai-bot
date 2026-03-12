package com.smartmoney.model;

/**
 * Represents a tracked wallet
 */
public record Wallet(
    String address,
    String label,       // human-readable name
    String notes        // any notes about this wallet
) {
    public Wallet(String address) {
        this(address, shortenAddress(address), null);
    }
    
    public Wallet(String address, String label) {
        this(address, label, null);
    }
    
    private static String shortenAddress(String address) {
        if (address == null || address.length() < 10) return address;
        return address.substring(0, 6) + "..." + address.substring(address.length() - 4);
    }
}
