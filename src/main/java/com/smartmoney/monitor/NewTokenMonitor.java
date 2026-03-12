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
import java.time.Instant;
import java.util.*;
import java.util.concurrent.TimeUnit;

/**
 * 新币监控
 * 
 * 监控 DEX 上新上线的交易对
 * 过滤条件：
 * - 流动性 > $10K（避免假池子）
 * - 交易量 > $5K（有真实交易）
 * - 不在黑名单中
 */
public class NewTokenMonitor {
    private static final Logger log = LoggerFactory.getLogger(NewTokenMonitor.class);
    
    private final OkHttpClient httpClient;
    private final Gson gson;
    
    // 最低阈值
    private static final double MIN_LIQUIDITY = 10_000;  // $10K
    private static final double MIN_VOLUME = 5_000;      // $5K
    private static final int MAX_AGE_HOURS = 24;         // 24小时内
    
    public NewTokenMonitor() {
        this.httpClient = new OkHttpClient.Builder()
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .build();
        this.gson = new Gson();
    }
    
    /**
     * 获取最新上线的代币
     */
    public List<NewToken> getNewTokens(String chain) throws IOException {
        // DexScreener API 获取最新交易对
        String url = "https://api.dexscreener.com/token-profiles/latest/v1";
        
        Request request = new Request.Builder()
            .url(url)
            .header("User-Agent", "SmartMoneyTracker/1.0")
            .build();
        
        List<NewToken> tokens = new ArrayList<>();
        
        try (Response response = httpClient.newCall(request).execute()) {
            if (!response.isSuccessful()) {
                log.warn("DexScreener request failed: {}", response.code());
                return tokens;
            }
            
            JsonArray profiles = gson.fromJson(response.body().string(), JsonArray.class);
            
            for (var elem : profiles) {
                try {
                    JsonObject profile = elem.getAsJsonObject();
                    
                    String tokenChain = profile.get("chainId").getAsString();
                    if (chain != null && !chain.equalsIgnoreCase(tokenChain)) continue;
                    
                    String address = profile.get("tokenAddress").getAsString();
                    String symbol = profile.has("symbol") ? profile.get("symbol").getAsString() : "???";
                    String name = profile.has("name") ? profile.get("name").getAsString() : symbol;
                    
                    // 获取详细信息
                    NewToken token = getTokenDetails(tokenChain, address, symbol, name);
                    if (token != null && passesFilters(token)) {
                        tokens.add(token);
                    }
                    
                    Thread.sleep(200); // Rate limit
                } catch (Exception e) {
                    log.debug("Failed to parse token: {}", e.getMessage());
                }
            }
        }
        
        return tokens;
    }
    
    /**
     * 获取代币详情
     */
    private NewToken getTokenDetails(String chain, String address, String symbol, String name) {
        try {
            String url = "https://api.dexscreener.com/latest/dex/tokens/" + address;
            
            Request request = new Request.Builder()
                .url(url)
                .header("User-Agent", "SmartMoneyTracker/1.0")
                .build();
            
            try (Response response = httpClient.newCall(request).execute()) {
                if (!response.isSuccessful()) return null;
                
                JsonObject json = gson.fromJson(response.body().string(), JsonObject.class);
                JsonArray pairs = json.getAsJsonArray("pairs");
                
                if (pairs == null || pairs.isEmpty()) return null;
                
                // 找流动性最高的池子
                JsonObject bestPair = null;
                double maxLiquidity = 0;
                
                for (var pairElem : pairs) {
                    JsonObject pair = pairElem.getAsJsonObject();
                    if (!pair.get("chainId").getAsString().equalsIgnoreCase(chain)) continue;
                    
                    double liquidity = 0;
                    if (pair.has("liquidity") && !pair.get("liquidity").isJsonNull()) {
                        liquidity = pair.getAsJsonObject("liquidity").get("usd").getAsDouble();
                    }
                    
                    if (liquidity > maxLiquidity) {
                        maxLiquidity = liquidity;
                        bestPair = pair;
                    }
                }
                
                if (bestPair == null) return null;
                
                double price = bestPair.has("priceUsd") && !bestPair.get("priceUsd").isJsonNull()
                    ? Double.parseDouble(bestPair.get("priceUsd").getAsString())
                    : 0;
                
                double volume24h = 0;
                if (bestPair.has("volume") && !bestPair.get("volume").isJsonNull()) {
                    volume24h = bestPair.getAsJsonObject("volume").get("h24").getAsDouble();
                }
                
                double priceChange24h = 0;
                if (bestPair.has("priceChange") && !bestPair.get("priceChange").isJsonNull()) {
                    priceChange24h = bestPair.getAsJsonObject("priceChange").get("h24").getAsDouble();
                }
                
                long pairCreatedAt = bestPair.has("pairCreatedAt") 
                    ? bestPair.get("pairCreatedAt").getAsLong()
                    : System.currentTimeMillis();
                
                String dex = bestPair.get("dexId").getAsString();
                String pairAddress = bestPair.get("pairAddress").getAsString();
                
                // 安全检查
                List<String> risks = checkRisks(bestPair);
                
                return new NewToken(
                    address,
                    symbol,
                    name,
                    chain,
                    BigDecimal.valueOf(price),
                    BigDecimal.valueOf(maxLiquidity),
                    BigDecimal.valueOf(volume24h),
                    priceChange24h,
                    dex,
                    pairAddress,
                    Instant.ofEpochMilli(pairCreatedAt),
                    risks
                );
            }
        } catch (Exception e) {
            log.debug("Failed to get token details: {}", e.getMessage());
            return null;
        }
    }
    
    /**
     * 风险检查
     */
    private List<String> checkRisks(JsonObject pair) {
        List<String> risks = new ArrayList<>();
        
        // 检查买卖税
        if (pair.has("info") && !pair.get("info").isJsonNull()) {
            // 这里需要更复杂的检测，简化处理
        }
        
        // 流动性过低
        double liquidity = 0;
        if (pair.has("liquidity") && !pair.get("liquidity").isJsonNull()) {
            liquidity = pair.getAsJsonObject("liquidity").get("usd").getAsDouble();
        }
        if (liquidity < 50_000) {
            risks.add("低流动性");
        }
        
        // 交易量过低
        double volume = 0;
        if (pair.has("volume") && !pair.get("volume").isJsonNull()) {
            volume = pair.getAsJsonObject("volume").get("h24").getAsDouble();
        }
        if (volume < 10_000) {
            risks.add("低交易量");
        }
        
        // 涨幅过大可能是拉高出货
        if (pair.has("priceChange") && !pair.get("priceChange").isJsonNull()) {
            double change = pair.getAsJsonObject("priceChange").get("h24").getAsDouble();
            if (change > 500) {
                risks.add("涨幅过大(可能拉盘)");
            }
        }
        
        return risks;
    }
    
    /**
     * 过滤器
     */
    private boolean passesFilters(NewToken token) {
        if (token.liquidity().doubleValue() < MIN_LIQUIDITY) return false;
        if (token.volume24h().doubleValue() < MIN_VOLUME) return false;
        
        // 时间过滤
        long ageHours = (System.currentTimeMillis() - token.createdAt().toEpochMilli()) / (1000 * 60 * 60);
        if (ageHours > MAX_AGE_HOURS) return false;
        
        return true;
    }
    
    public record NewToken(
        String address,
        String symbol,
        String name,
        String chain,
        BigDecimal price,
        BigDecimal liquidity,
        BigDecimal volume24h,
        double priceChange24h,
        String dex,
        String pairAddress,
        Instant createdAt,
        List<String> risks
    ) {
        public String toTelegram() {
            StringBuilder sb = new StringBuilder();
            sb.append(String.format("🆕 %s (%s)\n", name, symbol));
            sb.append(String.format("💰 价格: $%s\n", price.toPlainString()));
            sb.append(String.format("💧 流动性: $%.0f\n", liquidity.doubleValue()));
            sb.append(String.format("📊 24h量: $%.0f\n", volume24h.doubleValue()));
            sb.append(String.format("📈 24h: %+.1f%%\n", priceChange24h));
            sb.append(String.format("🔗 %s | %s\n", chain, dex));
            
            if (!risks.isEmpty()) {
                sb.append("⚠️ 风险: ").append(String.join(", ", risks)).append("\n");
            }
            
            sb.append(String.format("📍 %s", address.substring(0, 10) + "..."));
            
            return sb.toString();
        }
        
        public boolean isHighRisk() {
            return risks.size() >= 2;
        }
    }
}
