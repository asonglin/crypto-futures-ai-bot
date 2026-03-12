package com.smartmoney.mev;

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
import java.math.BigInteger;
import java.math.RoundingMode;
import java.util.*;
import java.util.concurrent.TimeUnit;

/**
 * 清算机器人 Demo
 * 
 * 原理：
 * 1. 监控借贷协议（如 Aave、Compound）的仓位
 * 2. 当用户的健康因子 < 1 时，可以被清算
 * 3. 清算者帮协议还债，获得抵押品 + 奖励（5-10%）
 * 
 * 这是教学 Demo，实际生产需要：
 * - 更快的节点连接
 * - Flashbots 防止被抢跑
 * - 更多协议支持
 */
public class LiquidationBot {
    private static final Logger log = LoggerFactory.getLogger(LiquidationBot.class);
    
    private final OkHttpClient httpClient;
    private final Gson gson;
    private final String rpcUrl;
    
    // Aave V3 合约地址 (Ethereum Mainnet)
    private static final String AAVE_POOL = "0x87870Bca3F3fD6335C3F4ce8392D69350B4fA4E2";
    private static final String AAVE_DATA_PROVIDER = "0x7B4EB56E7CD4b454BA8ff71E4518426369a138a3";
    
    // 清算阈值
    private static final BigDecimal LIQUIDATION_THRESHOLD = new BigDecimal("1.0");
    private static final BigDecimal MIN_PROFIT_USD = new BigDecimal("10"); // 最低利润 $10
    
    public LiquidationBot(String rpcUrl) {
        this.rpcUrl = rpcUrl;
        this.httpClient = new OkHttpClient.Builder()
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .build();
        this.gson = new Gson();
    }
    
    /**
     * 扫描可清算仓位（通过 Aave Subgraph）
     */
    public List<LiquidatablePosition> scanAavePositions() throws IOException {
        log.info("Scanning Aave positions...");
        
        // 使用 The Graph 查询 Aave 数据
        String graphUrl = "https://api.thegraph.com/subgraphs/name/aave/protocol-v3";
        
        // 查询健康因子低的仓位
        String query = """
            {
              users(
                first: 100,
                where: { borrowedReservesCount_gt: 0 },
                orderBy: healthFactor,
                orderDirection: asc
              ) {
                id
                healthFactor
                totalCollateralUSD
                totalDebtUSD
                reserves {
                  currentATokenBalance
                  currentVariableDebt
                  reserve {
                    symbol
                    underlyingAsset
                    liquidationBonus
                  }
                }
              }
            }
            """;
        
        JsonObject requestBody = new JsonObject();
        requestBody.addProperty("query", query);
        
        Request request = new Request.Builder()
            .url(graphUrl)
            .post(okhttp3.RequestBody.create(
                gson.toJson(requestBody),
                okhttp3.MediaType.parse("application/json")
            ))
            .build();
        
        List<LiquidatablePosition> positions = new ArrayList<>();
        
        try (Response response = httpClient.newCall(request).execute()) {
            if (!response.isSuccessful()) {
                log.warn("Graph query failed: {}", response.code());
                return positions;
            }
            
            JsonObject json = gson.fromJson(response.body().string(), JsonObject.class);
            
            if (!json.has("data")) {
                log.warn("No data in response");
                return positions;
            }
            
            JsonArray users = json.getAsJsonObject("data").getAsJsonArray("users");
            
            for (var userElem : users) {
                JsonObject user = userElem.getAsJsonObject();
                
                String address = user.get("id").getAsString();
                BigDecimal healthFactor = new BigDecimal(user.get("healthFactor").getAsString())
                    .divide(new BigDecimal("1e18"), 4, RoundingMode.HALF_UP);
                BigDecimal totalCollateral = new BigDecimal(user.get("totalCollateralUSD").getAsString());
                BigDecimal totalDebt = new BigDecimal(user.get("totalDebtUSD").getAsString());
                
                // 检查是否可清算
                if (healthFactor.compareTo(LIQUIDATION_THRESHOLD) < 0) {
                    // 计算预期利润（清算奖励通常 5-10%）
                    BigDecimal liquidationBonus = new BigDecimal("0.05"); // 保守估计 5%
                    BigDecimal maxLiquidatable = totalDebt.multiply(new BigDecimal("0.5")); // 最多清算 50%
                    BigDecimal expectedProfit = maxLiquidatable.multiply(liquidationBonus);
                    
                    if (expectedProfit.compareTo(MIN_PROFIT_USD) > 0) {
                        positions.add(new LiquidatablePosition(
                            address,
                            healthFactor,
                            totalCollateral,
                            totalDebt,
                            maxLiquidatable,
                            expectedProfit,
                            "Aave V3"
                        ));
                    }
                }
            }
        } catch (Exception e) {
            log.error("Failed to scan Aave: {}", e.getMessage());
        }
        
        log.info("Found {} liquidatable positions", positions.size());
        return positions;
    }
    
    /**
     * 扫描 Compound V3 仓位
     */
    public List<LiquidatablePosition> scanCompoundPositions() throws IOException {
        log.info("Scanning Compound positions...");
        
        // Compound V3 (Comet) 合约需要直接调用 RPC
        // 这里简化为演示
        
        List<LiquidatablePosition> positions = new ArrayList<>();
        
        // 实际实现需要：
        // 1. 获取所有有借款的账户（通过事件扫描或索引服务）
        // 2. 调用 isLiquidatable(address) 检查
        // 3. 计算利润
        
        return positions;
    }
    
    /**
     * 模拟清算（演示用，不实际执行）
     */
    public LiquidationResult simulateLiquidation(LiquidatablePosition position) {
        log.info("Simulating liquidation for {}", position.address());
        
        // 实际清算流程：
        // 1. 准备资金（闪电贷或自有资金）
        // 2. 调用协议的 liquidationCall
        // 3. 卖出获得的抵押品
        // 4. 偿还闪电贷
        // 5. 保留利润
        
        // Aave liquidationCall 参数：
        // - collateralAsset: 要获得的抵押品
        // - debtAsset: 要偿还的债务
        // - user: 被清算用户
        // - debtToCover: 偿还金额
        // - receiveAToken: 是否接收 aToken
        
        return new LiquidationResult(
            position.address(),
            true, // 模拟成功
            position.expectedProfit(),
            "模拟完成 - 预期利润: $" + position.expectedProfit().setScale(2, RoundingMode.HALF_UP)
        );
    }
    
    /**
     * 生成报告
     */
    public String generateReport(List<LiquidatablePosition> positions) {
        StringBuilder sb = new StringBuilder();
        sb.append("🔫 清算机会报告\n");
        sb.append("================\n\n");
        
        if (positions.isEmpty()) {
            sb.append("暂无可清算仓位\n\n");
            sb.append("💡 说明：\n");
            sb.append("- 市场平稳时清算机会少\n");
            sb.append("- 大跌时机会增多\n");
            sb.append("- 需要实时监控，抢在别人前面\n");
        } else {
            sb.append(String.format("发现 %d 个可清算仓位:\n\n", positions.size()));
            
            for (var pos : positions) {
                sb.append(String.format("📍 %s...\n", pos.address().substring(0, 10)));
                sb.append(String.format("   健康因子: %.4f\n", pos.healthFactor()));
                sb.append(String.format("   抵押品: $%.2f\n", pos.totalCollateral()));
                sb.append(String.format("   债务: $%.2f\n", pos.totalDebt()));
                sb.append(String.format("   预期利润: $%.2f\n", pos.expectedProfit()));
                sb.append(String.format("   协议: %s\n\n", pos.protocol()));
            }
        }
        
        sb.append("⚠️ 风险提示:\n");
        sb.append("- 清算竞争激烈，可能被抢跑\n");
        sb.append("- 需要 Gas 费用\n");
        sb.append("- 实际利润可能低于预期\n");
        
        return sb.toString();
    }
    
    public record LiquidatablePosition(
        String address,
        BigDecimal healthFactor,
        BigDecimal totalCollateral,
        BigDecimal totalDebt,
        BigDecimal maxLiquidatable,
        BigDecimal expectedProfit,
        String protocol
    ) {}
    
    public record LiquidationResult(
        String address,
        boolean success,
        BigDecimal profit,
        String message
    ) {}
}
