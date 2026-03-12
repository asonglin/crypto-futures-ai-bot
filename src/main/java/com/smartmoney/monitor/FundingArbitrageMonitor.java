package com.smartmoney.monitor;

import com.smartmoney.client.BinanceClient;
import com.smartmoney.client.BinanceClient.FundingRate;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.*;

/**
 * 资金费率套利监控
 * 
 * 策略：当费率极端时，做反向头寸+现货对冲，吃费率收益
 */
public class FundingArbitrageMonitor {
    private static final Logger log = LoggerFactory.getLogger(FundingArbitrageMonitor.class);
    
    private final BinanceClient binanceClient;
    
    // 阈值配置
    private static final double EXTREME_RATE = 0.0005;      // 0.05% 极端费率
    private static final double SUPER_EXTREME_RATE = 0.001; // 0.1% 超级极端
    private static final double MIN_ANNUAL_YIELD = 30.0;    // 最低年化 30%
    
    public FundingArbitrageMonitor(BinanceClient binanceClient) {
        this.binanceClient = binanceClient;
    }
    
    /**
     * 扫描套利机会
     */
    public List<ArbitrageOpportunity> scanOpportunities() throws IOException {
        List<FundingRate> allRates = binanceClient.getAllFundingRates();
        List<ArbitrageOpportunity> opportunities = new ArrayList<>();
        
        for (FundingRate rate : allRates) {
            double rateValue = rate.rate().doubleValue();
            double absRate = Math.abs(rateValue);
            
            if (absRate < EXTREME_RATE) continue;
            
            // 计算收益
            double dailyYield = absRate * 3 * 100;  // 每天3次
            double annualYield = dailyYield * 365;
            
            if (annualYield < MIN_ANNUAL_YIELD) continue;
            
            // 判断策略方向
            String strategy;
            String action;
            if (rateValue > 0) {
                // 正费率：空头收钱
                strategy = "现货买入 + 合约做空";
                action = "SHORT";
            } else {
                // 负费率：多头收钱
                strategy = "现货卖出/借币 + 合约做多";
                action = "LONG";
            }
            
            // 风险等级
            String risk;
            if (absRate >= SUPER_EXTREME_RATE) {
                risk = "⚠️ 高风险（费率可能反转）";
            } else {
                risk = "中风险";
            }
            
            opportunities.add(new ArbitrageOpportunity(
                rate.symbol().replace("USDT", ""),
                rate.rate(),
                BigDecimal.valueOf(annualYield).setScale(2, RoundingMode.HALF_UP),
                BigDecimal.valueOf(dailyYield).setScale(4, RoundingMode.HALF_UP),
                strategy,
                action,
                risk,
                rate.nextFundingTime()
            ));
        }
        
        // 按年化收益排序
        opportunities.sort((a, b) -> b.annualYield().compareTo(a.annualYield()));
        
        return opportunities;
    }
    
    /**
     * 生成套利报告
     */
    public ArbitrageReport generateReport() throws IOException {
        List<ArbitrageOpportunity> opportunities = scanOpportunities();
        
        List<ArbitrageOpportunity> topShort = opportunities.stream()
            .filter(o -> o.action().equals("SHORT"))
            .limit(5)
            .toList();
        
        List<ArbitrageOpportunity> topLong = opportunities.stream()
            .filter(o -> o.action().equals("LONG"))
            .limit(5)
            .toList();
        
        // 计算理论收益
        String recommendation;
        if (!opportunities.isEmpty()) {
            ArbitrageOpportunity best = opportunities.get(0);
            recommendation = String.format(
                "最佳机会: %s, 年化 %.1f%%, 策略: %s",
                best.symbol(), best.annualYield().doubleValue(), best.strategy()
            );
        } else {
            recommendation = "当前无显著套利机会";
        }
        
        return new ArbitrageReport(topShort, topLong, recommendation, opportunities.size());
    }
    
    public record ArbitrageOpportunity(
        String symbol,
        BigDecimal fundingRate,
        BigDecimal annualYield,
        BigDecimal dailyYield,
        String strategy,
        String action,       // SHORT or LONG
        String risk,
        long nextFundingTime
    ) {
        public String toNotification() {
            return String.format(
                "💰 %s\n" +
                "   费率: %.4f%% | 年化: %.1f%%\n" +
                "   策略: %s\n" +
                "   %s",
                symbol,
                fundingRate.doubleValue() * 100,
                annualYield.doubleValue(),
                strategy,
                risk
            );
        }
    }
    
    public record ArbitrageReport(
        List<ArbitrageOpportunity> shortOpportunities,
        List<ArbitrageOpportunity> longOpportunities,
        String recommendation,
        int totalOpportunities
    ) {
        public String toTelegram() {
            StringBuilder sb = new StringBuilder();
            sb.append("💰 资金费率套利机会\n\n");
            
            if (!shortOpportunities.isEmpty()) {
                sb.append("📉 做空吃费率（正费率）:\n");
                for (var opp : shortOpportunities) {
                    sb.append(String.format("• %s: %.4f%% (年化%.0f%%)\n",
                        opp.symbol(),
                        opp.fundingRate().doubleValue() * 100,
                        opp.annualYield().doubleValue()));
                }
                sb.append("\n");
            }
            
            if (!longOpportunities.isEmpty()) {
                sb.append("📈 做多吃费率（负费率）:\n");
                for (var opp : longOpportunities) {
                    sb.append(String.format("• %s: %.4f%% (年化%.0f%%)\n",
                        opp.symbol(),
                        opp.fundingRate().doubleValue() * 100,
                        opp.annualYield().doubleValue()));
                }
                sb.append("\n");
            }
            
            sb.append("💡 ").append(recommendation);
            
            return sb.toString();
        }
    }
}
