package com.smartmoney.client;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.util.concurrent.TimeUnit;

/**
 * Client for fetching market sentiment data
 */
public class SentimentClient {
    private static final Logger log = LoggerFactory.getLogger(SentimentClient.class);
    
    private final OkHttpClient httpClient;
    private final Gson gson;
    
    public SentimentClient() {
        this.httpClient = new OkHttpClient.Builder()
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .build();
        this.gson = new Gson();
    }
    
    /**
     * Get Fear & Greed Index from alternative.me
     */
    public FearGreedIndex getFearGreedIndex() throws IOException {
        String url = "https://api.alternative.me/fng/?limit=1";
        
        Request request = new Request.Builder().url(url).build();
        try (Response response = httpClient.newCall(request).execute()) {
            if (!response.isSuccessful()) {
                throw new IOException("Fear & Greed request failed: " + response.code());
            }
            
            JsonObject json = gson.fromJson(response.body().string(), JsonObject.class);
            JsonObject data = json.getAsJsonArray("data").get(0).getAsJsonObject();
            
            int value = data.get("value").getAsInt();
            String classification = data.get("value_classification").getAsString();
            long timestamp = data.get("timestamp").getAsLong();
            
            return new FearGreedIndex(value, classification, timestamp);
        }
    }
    
    /**
     * Get trending coins from CoinGecko
     */
    public TrendingCoins getTrendingCoins() throws IOException {
        String url = "https://api.coingecko.com/api/v3/search/trending";
        
        Request request = new Request.Builder()
            .url(url)
            .header("User-Agent", "SmartMoneyTracker/1.0")
            .build();
            
        try (Response response = httpClient.newCall(request).execute()) {
            if (!response.isSuccessful()) {
                throw new IOException("CoinGecko trending request failed: " + response.code());
            }
            
            JsonObject json = gson.fromJson(response.body().string(), JsonObject.class);
            var coins = json.getAsJsonArray("coins");
            
            String[] trending = new String[Math.min(coins.size(), 7)];
            for (int i = 0; i < trending.length; i++) {
                JsonObject item = coins.get(i).getAsJsonObject().getAsJsonObject("item");
                trending[i] = item.get("symbol").getAsString();
            }
            
            return new TrendingCoins(trending, System.currentTimeMillis());
        }
    }
    
    /**
     * Get global market data from CoinGecko
     */
    public GlobalMarketData getGlobalMarketData() throws IOException {
        String url = "https://api.coingecko.com/api/v3/global";
        
        Request request = new Request.Builder()
            .url(url)
            .header("User-Agent", "SmartMoneyTracker/1.0")
            .build();
            
        try (Response response = httpClient.newCall(request).execute()) {
            if (!response.isSuccessful()) {
                throw new IOException("CoinGecko global request failed: " + response.code());
            }
            
            JsonObject json = gson.fromJson(response.body().string(), JsonObject.class);
            JsonObject data = json.getAsJsonObject("data");
            
            double totalMarketCap = data.getAsJsonObject("total_market_cap").get("usd").getAsDouble();
            double totalVolume = data.getAsJsonObject("total_volume").get("usd").getAsDouble();
            double btcDominance = data.getAsJsonObject("market_cap_percentage").get("btc").getAsDouble();
            double marketCapChange24h = data.get("market_cap_change_percentage_24h_usd").getAsDouble();
            
            return new GlobalMarketData(totalMarketCap, totalVolume, btcDominance, marketCapChange24h);
        }
    }
    
    public record FearGreedIndex(int value, String classification, long timestamp) {
        public String emoji() {
            if (value <= 25) return "😱";      // Extreme Fear
            if (value <= 45) return "😰";      // Fear
            if (value <= 55) return "😐";      // Neutral
            if (value <= 75) return "😊";      // Greed
            return "🤑";                        // Extreme Greed
        }
        
        public String signal() {
            if (value <= 20) return "极度恐慌 - 可能是买入机会";
            if (value <= 40) return "恐慌 - 市场情绪低迷";
            if (value <= 60) return "中性 - 观望";
            if (value <= 80) return "贪婪 - 注意风险";
            return "极度贪婪 - 警惕回调";
        }
    }
    
    public record TrendingCoins(String[] symbols, long timestamp) {}
    
    public record GlobalMarketData(
        double totalMarketCapUsd, 
        double totalVolumeUsd, 
        double btcDominance,
        double marketCapChange24h
    ) {
        public String formatMarketCap() {
            if (totalMarketCapUsd >= 1e12) {
                return String.format("%.2fT", totalMarketCapUsd / 1e12);
            }
            return String.format("%.2fB", totalMarketCapUsd / 1e9);
        }
        
        public String formatVolume() {
            return String.format("%.2fB", totalVolumeUsd / 1e9);
        }
    }
}
