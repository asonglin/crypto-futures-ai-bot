package com.smartmoney.client;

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
import java.util.concurrent.TimeUnit;

/**
 * DexScreener API client for DEX price data
 */
public class DexScreenerClient {
    private static final Logger log = LoggerFactory.getLogger(DexScreenerClient.class);
    private static final String BASE_URL = "https://api.dexscreener.com/latest";
    
    private final OkHttpClient httpClient;
    private final Gson gson;
    
    public DexScreenerClient() {
        this.httpClient = new OkHttpClient.Builder()
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .build();
        this.gson = new Gson();
    }
    
    /**
     * Get token price from DEX
     */
    public TokenPrice getTokenPrice(String chain, String tokenAddress) throws IOException {
        String url = String.format("%s/dex/tokens/%s", BASE_URL, tokenAddress);
        
        Request request = new Request.Builder().url(url).build();
        try (Response response = httpClient.newCall(request).execute()) {
            if (!response.isSuccessful()) {
                throw new IOException("DexScreener request failed: " + response.code());
            }
            
            JsonObject json = gson.fromJson(response.body().string(), JsonObject.class);
            JsonArray pairs = json.getAsJsonArray("pairs");
            
            if (pairs == null || pairs.isEmpty()) {
                return null;
            }
            
            // Get the pair with highest liquidity
            JsonObject bestPair = null;
            double maxLiquidity = 0;
            
            for (var elem : pairs) {
                JsonObject pair = elem.getAsJsonObject();
                String pairChain = pair.get("chainId").getAsString();
                if (!chain.equalsIgnoreCase(pairChain)) continue;
                
                double liquidity = pair.has("liquidity") && !pair.get("liquidity").isJsonNull()
                    ? pair.getAsJsonObject("liquidity").get("usd").getAsDouble()
                    : 0;
                    
                if (liquidity > maxLiquidity) {
                    maxLiquidity = liquidity;
                    bestPair = pair;
                }
            }
            
            if (bestPair == null) return null;
            
            return new TokenPrice(
                bestPair.get("baseToken").getAsJsonObject().get("symbol").getAsString(),
                new BigDecimal(bestPair.get("priceUsd").getAsString()),
                bestPair.get("dexId").getAsString(),
                maxLiquidity
            );
        }
    }
    
    /**
     * Get BTC and ETH prices
     */
    public PriceSnapshot getMainPrices() throws IOException {
        // Use well-known pairs
        String url = BASE_URL + "/dex/pairs/ethereum/0x88e6a0c2ddd26feeb64f039a2c41296fcb3f5640"; // USDC-ETH on Uniswap
        
        Request request = new Request.Builder().url(url).build();
        try (Response response = httpClient.newCall(request).execute()) {
            if (!response.isSuccessful()) {
                throw new IOException("DexScreener request failed: " + response.code());
            }
            
            JsonObject json = gson.fromJson(response.body().string(), JsonObject.class);
            JsonObject pair = json.getAsJsonObject("pair");
            
            if (pair == null) return null;
            
            BigDecimal ethPrice = new BigDecimal(pair.get("priceUsd").getAsString());
            
            return new PriceSnapshot(null, ethPrice, System.currentTimeMillis());
        }
    }
    
    public record TokenPrice(String symbol, BigDecimal priceUsd, String dex, double liquidityUsd) {}
    public record PriceSnapshot(BigDecimal btcPrice, BigDecimal ethPrice, long timestamp) {}
}
