package com.smartmoney.monitor;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.TimeUnit;

/**
 * 链上大额转账监控
 * 
 * 监控逻辑：
 * - 大额转入交易所 → 可能要卖（利空）
 * - 大额转出交易所 → 可能要囤（利多）
 * - 稳定币大额转入交易所 → 可能要买（利多）
 */
public class WhaleAlertMonitor {
    private static final Logger log = LoggerFactory.getLogger(WhaleAlertMonitor.class);
    
    // 已知交易所地址标签（简化版，实际需要更完整的数据库）
    private static final Map<String, String> EXCHANGE_ADDRESSES = Map.of(
        "0x28c6c06298d514db089934071355e5743bf21d60", "Binance",
        "0x21a31ee1afc51d94c2efccaa2092ad1028285549", "Binance",
        "0xdfd5293d8e347dfe59e90efd55b2956a1343963d", "Binance",
        "0x56eddb7aa87536c09ccc2793473599fd21a8b17f", "Binance",
        "0x9696f59e4d72e237be84ffd425dcad154bf96976", "Binance",
        "0x4976a4a02f38326660d17bf34b431dc6e2eb2327", "Binance",
        "0xf977814e90da44bfa03b6295a0616a897441acec", "Binance",
        "0x3f5ce5fbfe3e9af3971dd833d26ba9b5c936f0be", "Binance",
        "0xd24400ae8bfebb18ca49be86258a3c749cf46853", "Gemini"
    );
    
    // 稳定币合约地址
    private static final Set<String> STABLECOINS = Set.of(
        "0xdac17f958d2ee523a2206206994597c13d831ec7", // USDT
        "0xa0b86991c6218b36c1d19d4a2e9eb0ce3606eb48", // USDC
        "0x6b175474e89094c44da98b954eedeac495271d0f", // DAI
        "0x4fabb145d64652a948d72533023f6e7a623c7c53"  // BUSD
    );
    
    private final OkHttpClient httpClient;
    private final Gson gson;
    private final String etherscanApiKey;
    
    public WhaleAlertMonitor(String etherscanApiKey) {
        this.etherscanApiKey = etherscanApiKey;
        this.httpClient = new OkHttpClient.Builder()
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .build();
        this.gson = new Gson();
    }
    
    /**
     * 分析单个交易是否为交易所相关的大额转账
     */
    public Optional<WhaleAlert> analyzeTransaction(String from, String to, 
            BigDecimal amount, String symbol, String txHash) {
        
        String fromExchange = EXCHANGE_ADDRESSES.get(from.toLowerCase());
        String toExchange = EXCHANGE_ADDRESSES.get(to.toLowerCase());
        
        boolean isStablecoin = STABLECOINS.contains(from.toLowerCase());
        
        if (fromExchange != null && toExchange == null) {
            // 从交易所转出
            return Optional.of(new WhaleAlert(
                txHash,
                AlertType.EXCHANGE_OUTFLOW,
                fromExchange,
                amount,
                symbol,
                "🟢 " + formatAmount(amount) + " " + symbol + " 从 " + fromExchange + " 转出",
                "可能在囤货，中长期利多",
                Instant.now()
            ));
        }
        
        if (toExchange != null && fromExchange == null) {
            // 转入交易所
            String signal;
            String emoji;
            if (isStablecoin) {
                signal = "稳定币入场，可能准备买入";
                emoji = "🟢";
            } else {
                signal = "可能准备卖出，短期利空";
                emoji = "🔴";
            }
            
            return Optional.of(new WhaleAlert(
                txHash,
                AlertType.EXCHANGE_INFLOW,
                toExchange,
                amount,
                symbol,
                emoji + " " + formatAmount(amount) + " " + symbol + " 转入 " + toExchange,
                signal,
                Instant.now()
            ));
        }
        
        return Optional.empty();
    }
    
    /**
     * 获取最近的大额 ETH 转账
     */
    public List<WhaleAlert> getRecentLargeTransfers(int blockCount) throws IOException {
        // 获取当前区块
        String blockUrl = String.format(
            "https://api.etherscan.io/v2/api?chainid=1&module=proxy&action=eth_blockNumber&apikey=%s",
            etherscanApiKey
        );
        
        Request blockRequest = new Request.Builder().url(blockUrl).build();
        long currentBlock;
        try (Response response = httpClient.newCall(blockRequest).execute()) {
            JsonObject json = gson.fromJson(response.body().string(), JsonObject.class);
            String hex = json.get("result").getAsString();
            currentBlock = Long.parseLong(hex.substring(2), 16);
        }
        
        long startBlock = currentBlock - blockCount;
        
        // 这里简化处理，实际应该用更高效的方式
        // 比如订阅 WebSocket 或使用专门的 whale alert API
        
        List<WhaleAlert> alerts = new ArrayList<>();
        
        // 检查已知交易所地址的最近转账
        for (String exchangeAddr : EXCHANGE_ADDRESSES.keySet()) {
            try {
                Thread.sleep(250); // Rate limiting
                
                String url = String.format(
                    "https://api.etherscan.io/v2/api?chainid=1&module=account&action=txlist&address=%s&startblock=%d&endblock=%d&sort=desc&apikey=%s",
                    exchangeAddr, startBlock, currentBlock, etherscanApiKey
                );
                
                Request request = new Request.Builder().url(url).build();
                try (Response response = httpClient.newCall(request).execute()) {
                    JsonObject json = gson.fromJson(response.body().string(), JsonObject.class);
                    
                    if (!"1".equals(json.get("status").getAsString())) continue;
                    
                    JsonArray txs = json.getAsJsonArray("result");
                    for (var elem : txs) {
                        JsonObject tx = elem.getAsJsonObject();
                        
                        BigDecimal value = new BigDecimal(tx.get("value").getAsString())
                            .divide(new BigDecimal("1e18"), 4, RoundingMode.HALF_UP);
                        
                        // 只关注大额（> 100 ETH）
                        if (value.doubleValue() < 100) continue;
                        
                        String from = tx.get("from").getAsString();
                        String to = tx.get("to").getAsString();
                        String hash = tx.get("hash").getAsString();
                        
                        analyzeTransaction(from, to, value, "ETH", hash)
                            .ifPresent(alerts::add);
                    }
                }
            } catch (Exception e) {
                log.warn("Failed to check exchange {}: {}", exchangeAddr, e.getMessage());
            }
        }
        
        return alerts;
    }
    
    private String formatAmount(BigDecimal amount) {
        if (amount.doubleValue() >= 1_000_000) {
            return String.format("%.2fM", amount.doubleValue() / 1_000_000);
        } else if (amount.doubleValue() >= 1_000) {
            return String.format("%.2fK", amount.doubleValue() / 1_000);
        }
        return amount.toPlainString();
    }
    
    public enum AlertType {
        EXCHANGE_INFLOW,   // 转入交易所
        EXCHANGE_OUTFLOW,  // 从交易所转出
        WHALE_TRANSFER     // 大户之间转账
    }
    
    public record WhaleAlert(
        String txHash,
        AlertType type,
        String exchange,
        BigDecimal amount,
        String symbol,
        String title,
        String signal,
        Instant timestamp
    ) {
        public String toTelegram() {
            return String.format("%s\n💡 %s\n🔗 etherscan.io/tx/%s",
                title, signal, txHash.substring(0, 16) + "...");
        }
    }
}
