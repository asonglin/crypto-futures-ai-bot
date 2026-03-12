package com.smartmoney.monitor;

import com.smartmoney.client.BinanceClient;
import com.smartmoney.client.BinanceClient.FundingRate;
import com.smartmoney.client.BinanceClient.SpreadInfo;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.math.BigDecimal;
import java.util.*;
import java.util.stream.Collectors;

/**
 * Monitor for arbitrage opportunities
 */
public class ArbitrageMonitor {
    private static final Logger log = LoggerFactory.getLogger(ArbitrageMonitor.class);
    
    private final BinanceClient binanceClient;
    
    // Thresholds
    private static final double EXTREME_FUNDING_THRESHOLD = 0.001;  // 0.1%
    private static final double HIGH_FUNDING_THRESHOLD = 0.0005;    // 0.05%
    private static final double SPREAD_THRESHOLD = 0.5;             // 0.5%
    
    public ArbitrageMonitor(BinanceClient binanceClient) {
        this.binanceClient = binanceClient;
    }
    
    /**
     * Scan for funding rate opportunities
     */
    public FundingOpportunities scanFundingRates() throws IOException {
        List<FundingRate> allRates = binanceClient.getAllFundingRates();
        
        // Filter significant rates
        List<FundingRate> extremePositive = allRates.stream()
            .filter(r -> r.rate().doubleValue() > EXTREME_FUNDING_THRESHOLD)
            .sorted((a, b) -> b.rate().compareTo(a.rate()))
            .limit(5)
            .toList();
        
        List<FundingRate> extremeNegative = allRates.stream()
            .filter(r -> r.rate().doubleValue() < -EXTREME_FUNDING_THRESHOLD)
            .sorted(Comparator.comparing(FundingRate::rate))
            .limit(5)
            .toList();
        
        List<FundingRate> highPositive = allRates.stream()
            .filter(r -> r.rate().doubleValue() > HIGH_FUNDING_THRESHOLD 
                      && r.rate().doubleValue() <= EXTREME_FUNDING_THRESHOLD)
            .sorted((a, b) -> b.rate().compareTo(a.rate()))
            .limit(5)
            .toList();
        
        // Calculate average funding rate
        double avgRate = allRates.stream()
            .mapToDouble(r -> r.rate().doubleValue())
            .average()
            .orElse(0);
        
        return new FundingOpportunities(
            extremePositive,
            extremeNegative,
            highPositive,
            new BigDecimal(String.valueOf(avgRate)),
            allRates.size()
        );
    }
    
    /**
     * Check spot-futures spread for main coins
     */
    public List<SpreadInfo> checkMainSpreads() throws IOException {
        List<SpreadInfo> spreads = new ArrayList<>();
        
        String[] mainSymbols = {"BTCUSDT", "ETHUSDT", "SOLUSDT", "BNBUSDT"};
        
        for (String symbol : mainSymbols) {
            try {
                SpreadInfo spread = binanceClient.getSpotFuturesSpread(symbol);
                spreads.add(spread);
                Thread.sleep(100); // Rate limiting
            } catch (Exception e) {
                log.warn("Failed to get spread for {}: {}", symbol, e.getMessage());
            }
        }
        
        return spreads;
    }
    
    /**
     * Generate arbitrage report
     */
    public ArbitrageReport generateReport() throws IOException {
        FundingOpportunities funding = scanFundingRates();
        List<SpreadInfo> spreads = checkMainSpreads();
        
        List<String> opportunities = new ArrayList<>();
        
        // Check for funding rate opportunities
        for (FundingRate rate : funding.extremePositive()) {
            double annualized = rate.annualizedRate().doubleValue();
            opportunities.add(String.format(
                "🔴 %s 资金费率 %.4f%% (年化 %.1f%%) - 空头获得费率",
                rate.symbol().replace("USDT", ""),
                rate.rate().doubleValue() * 100,
                annualized
            ));
        }
        
        for (FundingRate rate : funding.extremeNegative()) {
            double annualized = rate.annualizedRate().abs().doubleValue();
            opportunities.add(String.format(
                "🟢 %s 资金费率 %.4f%% (年化 %.1f%%) - 多头获得费率",
                rate.symbol().replace("USDT", ""),
                rate.rate().doubleValue() * 100,
                annualized
            ));
        }
        
        // Check for spread opportunities
        for (SpreadInfo spread : spreads) {
            if (spread.spreadPercent().abs().doubleValue() > SPREAD_THRESHOLD) {
                String direction = spread.spreadPercent().doubleValue() > 0 ? "期货溢价" : "期货折价";
                opportunities.add(String.format(
                    "📊 %s %s %.2f%% - 现货 $%.2f / 期货 $%.2f",
                    spread.symbol().replace("USDT", ""),
                    direction,
                    spread.spreadPercent().abs().doubleValue(),
                    spread.spotPrice().doubleValue(),
                    spread.futuresPrice().doubleValue()
                ));
            }
        }
        
        // Market sentiment from funding
        String marketSentiment;
        double avgFunding = funding.averageRate().doubleValue();
        if (avgFunding > 0.0003) {
            marketSentiment = "市场整体偏多，多头支付费率";
        } else if (avgFunding < -0.0003) {
            marketSentiment = "市场整体偏空，空头支付费率";
        } else {
            marketSentiment = "市场情绪中性";
        }
        
        return new ArbitrageReport(
            funding,
            spreads,
            opportunities,
            marketSentiment
        );
    }
    
    public record FundingOpportunities(
        List<FundingRate> extremePositive,
        List<FundingRate> extremeNegative,
        List<FundingRate> highPositive,
        BigDecimal averageRate,
        int totalPairs
    ) {}
    
    public record ArbitrageReport(
        FundingOpportunities funding,
        List<SpreadInfo> spreads,
        List<String> opportunities,
        String marketSentiment
    ) {
        public boolean hasOpportunities() {
            return !opportunities.isEmpty();
        }
    }
}
