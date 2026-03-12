package com.smartmoney.mev;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.*;
import java.util.concurrent.TimeUnit;

/**
 * DEX 套利机器人 Demo
 * 
 * 原理：
 * 1. 同一个代币在不同 DEX 上价格不同
 * 2. 在便宜的 DEX 买入，贵的 DEX 卖出
 * 3. 通常用闪电贷实现无本金套利
 * 
 * 类型：
 * - 两点套利：A→B（在 DEX1 买 A，在 DEX2 卖 A）
 * - 三角套利：A→B→C→A（循环回来赚差价）
 */
public class ArbitrageBot {
    private static final Logger log = LoggerFactory.getLogger(ArbitrageBot.class);
    
    private final OkHttpClient httpClient;
    private final Gson gson;
    
    // 最小利润率（扣除 Gas 后）
    private static final BigDecimal MIN_PROFIT_PERCENT = new BigDecimal("0.5"); // 0.5%
    
    // DEX 列表
    private static final List<DexInfo> DEXES = List.of(
        new DexInfo("uniswap-v3", "Uniswap V3", "0x68b3465833fb72A70ecDF485E0e4C7bD8665Fc45"),
        new DexInfo("sushiswap", "SushiSwap", "0xd9e1cE17f2641f24aE83637ab66a2cca9C378B9F"),
        new DexInfo("curve", "Curve", "0x99a58482BD75cbab83b27EC03CA68fF489b5788f"),
        new DexInfo("balancer", "Balancer", "0xBA12222222228d8Ba445958a75a0704d566BF2C8")
    );
    
    // 热门代币对
    private static final List<TokenPair> TOKEN_PAIRS = List.of(
        new TokenPair("WETH", "0xC02aaA39b223FE8D0A0e5C4F27eAD9083C756Cc2", 
                      "USDC", "0xA0b86991c6218b36c1d19D4a2e9Eb0cE3606eB48"),
        new TokenPair("WETH", "0xC02aaA39b223FE8D0A0e5C4F27eAD9083C756Cc2",
                      "USDT", "0xdAC17F958D2ee523a2206206994597C13D831ec7"),
        new TokenPair("WBTC", "0x2260FAC5E5542a773Aa44fBCfeDf7C193bc2C599",
                      "WETH", "0xC02aaA39b223FE8D0A0e5C4F27eAD9083C756Cc2")
    );
    
    public ArbitrageBot() {
        this.httpClient = new OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(10, TimeUnit.SECONDS)
            .build();
        this.gson = new Gson();
    }
    
    /**
     * 扫描两点套利机会
     */
    public List<ArbitrageOpportunity> scanTwoPointArbitrage() throws IOException {
        log.info("Scanning two-point arbitrage opportunities...");
        
        List<ArbitrageOpportunity> opportunities = new ArrayList<>();
        
        for (TokenPair pair : TOKEN_PAIRS) {
            Map<String, BigDecimal> prices = new HashMap<>();
            
            // 获取各 DEX 价格
            for (DexInfo dex : DEXES) {
                try {
                    BigDecimal price = getPriceFromDexScreener(pair, dex.id());
                    if (price != null && price.compareTo(BigDecimal.ZERO) > 0) {
                        prices.put(dex.id(), price);
                    }
                } catch (Exception e) {
                    log.debug("Failed to get price from {}: {}", dex.name(), e.getMessage());
                }
            }
            
            if (prices.size() < 2) continue;
            
            // 找最高和最低价
            String minDex = null, maxDex = null;
            BigDecimal minPrice = null, maxPrice = null;
            
            for (var entry : prices.entrySet()) {
                if (minPrice == null || entry.getValue().compareTo(minPrice) < 0) {
                    minPrice = entry.getValue();
                    minDex = entry.getKey();
                }
                if (maxPrice == null || entry.getValue().compareTo(maxPrice) > 0) {
                    maxPrice = entry.getValue();
                    maxDex = entry.getKey();
                }
            }
            
            if (minDex == null || maxDex == null || minDex.equals(maxDex)) continue;
            
            // 计算价差
            BigDecimal spread = maxPrice.subtract(minPrice)
                .divide(minPrice, 6, RoundingMode.HALF_UP)
                .multiply(new BigDecimal("100"));
            
            // 扣除预估成本（Gas + 滑点）
            BigDecimal estimatedCost = new BigDecimal("0.3"); // 假设 0.3%
            BigDecimal netProfit = spread.subtract(estimatedCost);
            
            if (netProfit.compareTo(MIN_PROFIT_PERCENT) > 0) {
                opportunities.add(new ArbitrageOpportunity(
                    pair.baseSymbol() + "/" + pair.quoteSymbol(),
                    minDex,
                    maxDex,
                    minPrice,
                    maxPrice,
                    spread,
                    netProfit,
                    "两点套利"
                ));
            }
        }
        
        // 按利润排序
        opportunities.sort((a, b) -> b.netProfitPercent().compareTo(a.netProfitPercent()));
        
        log.info("Found {} arbitrage opportunities", opportunities.size());
        return opportunities;
    }
    
    /**
     * 扫描三角套利（简化版）
     */
    public List<ArbitrageOpportunity> scanTriangularArbitrage() {
        log.info("Scanning triangular arbitrage...");
        
        // 三角套利示例路径：
        // USDC → WETH → WBTC → USDC
        // 如果最终 USDC 数量 > 初始数量，就有利润
        
        // 实际实现需要：
        // 1. 构建代币图
        // 2. BFS/DFS 搜索所有环路
        // 3. 计算每条路径的收益
        // 4. 考虑滑点和 Gas
        
        return List.of(); // 简化返回
    }
    
    /**
     * 从 DexScreener 获取价格
     */
    private BigDecimal getPriceFromDexScreener(TokenPair pair, String dexId) throws IOException {
        String url = String.format(
            "https://api.dexscreener.com/latest/dex/pairs/ethereum/%s",
            pair.baseAddress()
        );
        
        Request request = new Request.Builder()
            .url(url)
            .header("User-Agent", "SmartMoneyTracker/1.0")
            .build();
        
        try (Response response = httpClient.newCall(request).execute()) {
            if (!response.isSuccessful()) return null;
            
            JsonObject json = gson.fromJson(response.body().string(), JsonObject.class);
            var pairs = json.getAsJsonArray("pairs");
            
            if (pairs == null) return null;
            
            for (var pairElem : pairs) {
                JsonObject p = pairElem.getAsJsonObject();
                String pairDex = p.get("dexId").getAsString();
                
                if (pairDex.equalsIgnoreCase(dexId)) {
                    return new BigDecimal(p.get("priceUsd").getAsString());
                }
            }
        }
        
        return null;
    }
    
    /**
     * 生成报告
     */
    public String generateReport(List<ArbitrageOpportunity> opportunities) {
        StringBuilder sb = new StringBuilder();
        sb.append("⚡ DEX 套利机会\n");
        sb.append("================\n\n");
        
        if (opportunities.isEmpty()) {
            sb.append("暂无显著套利机会\n\n");
            sb.append("💡 说明：\n");
            sb.append("- 主流交易对套利机会被机器人占满\n");
            sb.append("- 长尾代币可能有机会，但流动性风险大\n");
            sb.append("- 需要毫秒级响应才能抢到\n");
        } else {
            for (var opp : opportunities) {
                sb.append(String.format("📊 %s\n", opp.pair()));
                sb.append(String.format("   买入: %s @ $%s\n", opp.buyDex(), opp.buyPrice().setScale(4, RoundingMode.HALF_UP)));
                sb.append(String.format("   卖出: %s @ $%s\n", opp.sellDex(), opp.sellPrice().setScale(4, RoundingMode.HALF_UP)));
                sb.append(String.format("   价差: %.2f%% | 净利润: %.2f%%\n\n", 
                    opp.spreadPercent().doubleValue(), opp.netProfitPercent().doubleValue()));
            }
        }
        
        sb.append("⚠️ 注意:\n");
        sb.append("- 以上是快照数据，实际执行时价格已变\n");
        sb.append("- 需要原子交易（闪电贷）防止价格变动\n");
        sb.append("- Gas 费用可能吃掉利润\n");
        
        return sb.toString();
    }
    
    public record DexInfo(String id, String name, String router) {}
    public record TokenPair(String baseSymbol, String baseAddress, String quoteSymbol, String quoteAddress) {}
    
    public record ArbitrageOpportunity(
        String pair,
        String buyDex,
        String sellDex,
        BigDecimal buyPrice,
        BigDecimal sellPrice,
        BigDecimal spreadPercent,
        BigDecimal netProfitPercent,
        String type
    ) {}
}
