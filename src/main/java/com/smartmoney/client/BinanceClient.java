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
import java.util.*;
import java.util.concurrent.TimeUnit;

/**
 * Binance API client for CEX prices and funding rates
 */
public class BinanceClient {
    private static final Logger log = LoggerFactory.getLogger(BinanceClient.class);
    private static final String SPOT_URL = "https://api.binance.com/api/v3";
    private static final String FUTURES_URL = "https://fapi.binance.com/fapi/v1";
    
    private final OkHttpClient httpClient;
    private final Gson gson;
    
    public BinanceClient() {
        this.httpClient = new OkHttpClient.Builder()
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .build();
        this.gson = new Gson();
    }
    
    /**
     * Get spot price for a symbol
     */
    public BigDecimal getSpotPrice(String symbol) throws IOException {
        String url = String.format("%s/ticker/price?symbol=%s", SPOT_URL, symbol);
        
        Request request = new Request.Builder().url(url).build();
        try (Response response = httpClient.newCall(request).execute()) {
            if (!response.isSuccessful()) {
                throw new IOException("Binance request failed: " + response.code());
            }
            
            JsonObject json = gson.fromJson(response.body().string(), JsonObject.class);
            return new BigDecimal(json.get("price").getAsString());
        }
    }
    
    /**
     * Get futures price for a symbol
     */
    public BigDecimal getFuturesPrice(String symbol) throws IOException {
        String url = String.format("%s/ticker/price?symbol=%s", FUTURES_URL, symbol);
        
        Request request = new Request.Builder().url(url).build();
        try (Response response = httpClient.newCall(request).execute()) {
            if (!response.isSuccessful()) {
                throw new IOException("Binance futures request failed: " + response.code());
            }
            
            JsonObject json = gson.fromJson(response.body().string(), JsonObject.class);
            return new BigDecimal(json.get("price").getAsString());
        }
    }
    
    /**
     * Get funding rate for perpetual futures
     */
    public FundingRate getFundingRate(String symbol) throws IOException {
        String url = String.format("%s/fundingRate?symbol=%s&limit=1", FUTURES_URL, symbol);
        
        Request request = new Request.Builder().url(url).build();
        try (Response response = httpClient.newCall(request).execute()) {
            if (!response.isSuccessful()) {
                throw new IOException("Binance funding rate request failed: " + response.code());
            }
            
            JsonArray arr = gson.fromJson(response.body().string(), JsonArray.class);
            if (arr.isEmpty()) return null;
            
            JsonObject data = arr.get(0).getAsJsonObject();
            return new FundingRate(
                symbol,
                new BigDecimal(data.get("fundingRate").getAsString()),
                data.get("fundingTime").getAsLong()
            );
        }
    }
    
    /**
     * Get all perpetual funding rates
     */
    public List<FundingRate> getAllFundingRates() throws IOException {
        String url = FUTURES_URL + "/premiumIndex";
        
        Request request = new Request.Builder().url(url).build();
        try (Response response = httpClient.newCall(request).execute()) {
            if (!response.isSuccessful()) {
                throw new IOException("Binance funding rates request failed: " + response.code());
            }
            
            JsonArray arr = gson.fromJson(response.body().string(), JsonArray.class);
            List<FundingRate> rates = new ArrayList<>();
            
            for (var elem : arr) {
                JsonObject data = elem.getAsJsonObject();
                String symbol = data.get("symbol").getAsString();
                
                // Only USDT perpetuals
                if (!symbol.endsWith("USDT")) continue;
                
                BigDecimal rate = new BigDecimal(data.get("lastFundingRate").getAsString());
                long time = data.get("nextFundingTime").getAsLong();
                
                rates.add(new FundingRate(symbol, rate, time));
            }
            
            return rates;
        }
    }
    
    /**
     * Get spot-futures price spread (basis)
     */
    public SpreadInfo getSpotFuturesSpread(String symbol) throws IOException {
        BigDecimal spotPrice = getSpotPrice(symbol);
        BigDecimal futuresPrice = getFuturesPrice(symbol);
        
        // Spread = (futures - spot) / spot * 100
        BigDecimal spread = futuresPrice.subtract(spotPrice)
            .divide(spotPrice, 6, BigDecimal.ROUND_HALF_UP)
            .multiply(new BigDecimal("100"));
        
        return new SpreadInfo(symbol, spotPrice, futuresPrice, spread);
    }
    
    public record FundingRate(String symbol, BigDecimal rate, long nextFundingTime) {
        /**
         * Annualized rate (assuming 3 fundings per day)
         */
        public BigDecimal annualizedRate() {
            return rate.multiply(new BigDecimal("3")).multiply(new BigDecimal("365")).multiply(new BigDecimal("100"));
        }
        
        /**
         * Is this an extreme funding rate?
         */
        public boolean isExtreme() {
            double r = rate.abs().doubleValue();
            return r > 0.001; // > 0.1%
        }
    }
    
    public record SpreadInfo(String symbol, BigDecimal spotPrice, BigDecimal futuresPrice, BigDecimal spreadPercent) {}
}
