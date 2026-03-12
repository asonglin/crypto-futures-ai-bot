package com.smartmoney.stock;

import com.smartmoney.stock.AStockClient.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.*;

/**
 * 基本面分析器
 * 
 * 筛选条件：
 * 1. 业绩拐点 - 净利润由负转正，或增速大幅提升
 * 2. 高成长 - 营收/利润持续高增长
 * 3. 低估值 - PE/PB 处于历史低位
 * 4. 北向资金 - 外资持续加仓
 * 5. ROE 改善 - 盈利能力提升
 */
public class FundamentalAnalyzer {
    private static final Logger log = LoggerFactory.getLogger(FundamentalAnalyzer.class);
    
    private final AStockClient stockClient;
    
    // 筛选阈值
    private static final BigDecimal HIGH_GROWTH_THRESHOLD = new BigDecimal("30");  // 30% 以上算高增长
    private static final BigDecimal TURNAROUND_THRESHOLD = new BigDecimal("50");   // 业绩大幅改善
    private static final BigDecimal LOW_PE_THRESHOLD = new BigDecimal("20");       // PE < 20 算低估
    private static final BigDecimal HIGH_ROE_THRESHOLD = new BigDecimal("15");     // ROE > 15% 算优秀
    
    public FundamentalAnalyzer(AStockClient stockClient) {
        this.stockClient = stockClient;
    }
    
    /**
     * 分析单只股票
     */
    public StockAnalysis analyzeStock(String code) {
        try {
            StockQuote quote = stockClient.getQuote(code);
            FinancialData financial = stockClient.getFinancialData(code);
            NorthboundHolding northbound = stockClient.getNorthboundHolding(code);
            
            if (quote == null) {
                return null;
            }
            
            List<String> highlights = new ArrayList<>();
            List<String> risks = new ArrayList<>();
            int score = 50; // 基础分
            
            // 1. 业绩分析
            if (financial != null) {
                // 利润增长
                if (financial.profitGrowth() != null) {
                    if (financial.profitGrowth().compareTo(TURNAROUND_THRESHOLD) > 0) {
                        highlights.add("🚀 业绩大幅增长 " + financial.profitGrowth().setScale(1, RoundingMode.HALF_UP) + "%");
                        score += 20;
                    } else if (financial.profitGrowth().compareTo(HIGH_GROWTH_THRESHOLD) > 0) {
                        highlights.add("📈 业绩高增长 " + financial.profitGrowth().setScale(1, RoundingMode.HALF_UP) + "%");
                        score += 15;
                    } else if (financial.profitGrowth().compareTo(BigDecimal.ZERO) < 0) {
                        risks.add("📉 业绩下滑 " + financial.profitGrowth().setScale(1, RoundingMode.HALF_UP) + "%");
                        score -= 15;
                    }
                }
                
                // 营收增长
                if (financial.revenueGrowth() != null && 
                    financial.revenueGrowth().compareTo(HIGH_GROWTH_THRESHOLD) > 0) {
                    highlights.add("💰 营收高增长 " + financial.revenueGrowth().setScale(1, RoundingMode.HALF_UP) + "%");
                    score += 10;
                }
                
                // ROE
                if (financial.roe() != null) {
                    if (financial.roe().compareTo(HIGH_ROE_THRESHOLD) > 0) {
                        highlights.add("⭐ ROE 优秀 " + financial.roe().setScale(1, RoundingMode.HALF_UP) + "%");
                        score += 10;
                    } else if (financial.roe().compareTo(new BigDecimal("5")) < 0) {
                        risks.add("⚠️ ROE 较低");
                        score -= 5;
                    }
                }
            }
            
            // 2. 估值分析
            if (quote.pe() != null && quote.pe().compareTo(BigDecimal.ZERO) > 0) {
                if (quote.pe().compareTo(LOW_PE_THRESHOLD) < 0) {
                    highlights.add("💎 低估值 PE " + quote.pe().setScale(1, RoundingMode.HALF_UP));
                    score += 10;
                } else if (quote.pe().compareTo(new BigDecimal("50")) > 0) {
                    risks.add("⚠️ 估值较高 PE " + quote.pe().setScale(1, RoundingMode.HALF_UP));
                    score -= 10;
                }
            }
            
            // 3. 北向资金
            if (northbound != null && northbound.sharesChange() != null) {
                if (northbound.sharesChange().compareTo(BigDecimal.ZERO) > 0) {
                    highlights.add("🌏 北向资金加仓");
                    score += 10;
                } else if (northbound.sharesChange().compareTo(BigDecimal.ZERO) < 0) {
                    risks.add("🌏 北向资金减仓");
                    score -= 5;
                }
            }
            
            // 确定评级
            String rating;
            if (score >= 80) {
                rating = "强烈推荐 ⭐⭐⭐";
            } else if (score >= 65) {
                rating = "推荐 ⭐⭐";
            } else if (score >= 50) {
                rating = "中性 ⭐";
            } else {
                rating = "谨慎";
            }
            
            return new StockAnalysis(
                code,
                quote.name(),
                quote,
                financial,
                northbound,
                score,
                rating,
                highlights,
                risks
            );
            
        } catch (Exception e) {
            log.error("Failed to analyze stock {}: {}", code, e.getMessage());
            return null;
        }
    }
    
    /**
     * 扫描基本面改善的股票
     */
    public List<StockAnalysis> scanFundamentalImprovement(List<String> watchlist) {
        List<StockAnalysis> results = new ArrayList<>();
        
        for (String code : watchlist) {
            try {
                StockAnalysis analysis = analyzeStock(code);
                if (analysis != null && analysis.score() >= 60) {
                    results.add(analysis);
                }
                Thread.sleep(500); // 避免请求过快
            } catch (Exception e) {
                log.warn("Failed to scan {}: {}", code, e.getMessage());
            }
        }
        
        // 按分数排序
        results.sort((a, b) -> Integer.compare(b.score(), a.score()));
        
        return results;
    }
    
    /**
     * 从涨幅榜筛选有基本面支撑的股票
     */
    public List<StockAnalysis> scanFromTopGainers(int limit) {
        try {
            List<StockQuote> gainers = stockClient.getTopGainers(limit);
            List<String> codes = gainers.stream().map(StockQuote::code).toList();
            return scanFundamentalImprovement(codes);
        } catch (Exception e) {
            log.error("Failed to scan top gainers: {}", e.getMessage());
            return List.of();
        }
    }
    
    /**
     * 生成分析报告
     */
    public String generateReport(StockAnalysis analysis) {
        if (analysis == null) return "分析失败";
        
        StringBuilder sb = new StringBuilder();
        
        sb.append(String.format("📊 %s (%s)\n", analysis.name(), analysis.code()));
        sb.append(String.format("评级: %s | 综合评分: %d\n\n", analysis.rating(), analysis.score()));
        
        // 行情数据
        if (analysis.quote() != null) {
            StockQuote q = analysis.quote();
            sb.append("【行情】\n");
            if (q.price() != null) sb.append(String.format("• 现价: %.2f", q.price()));
            if (q.changePercent() != null) sb.append(String.format(" (%+.2f%%)\n", q.changePercent()));
            if (q.marketCap() != null) sb.append(String.format("• 市值: %.0f亿\n", q.marketCap()));
            if (q.pe() != null) sb.append(String.format("• PE: %.1f", q.pe()));
            if (q.pb() != null) sb.append(String.format(" | PB: %.2f\n", q.pb()));
            sb.append("\n");
        }
        
        // 财务数据
        if (analysis.financial() != null) {
            FinancialData f = analysis.financial();
            sb.append("【财务】(" + f.reportDate() + ")\n");
            if (f.revenue() != null) sb.append(String.format("• 营收: %.2f亿\n", f.revenue().divide(new BigDecimal("100000000"), 2, RoundingMode.HALF_UP)));
            if (f.netProfit() != null) sb.append(String.format("• 净利润: %.2f亿\n", f.netProfit().divide(new BigDecimal("100000000"), 2, RoundingMode.HALF_UP)));
            if (f.revenueGrowth() != null) sb.append(String.format("• 营收增长: %+.1f%%\n", f.revenueGrowth()));
            if (f.profitGrowth() != null) sb.append(String.format("• 利润增长: %+.1f%%\n", f.profitGrowth()));
            if (f.roe() != null) sb.append(String.format("• ROE: %.1f%%\n", f.roe()));
            sb.append("\n");
        }
        
        // 北向资金
        if (analysis.northbound() != null) {
            NorthboundHolding n = analysis.northbound();
            sb.append("【北向资金】\n");
            if (n.holdRatio() != null) sb.append(String.format("• 持股比例: %.2f%%\n", n.holdRatio()));
            if (n.sharesChange() != null) {
                String direction = n.sharesChange().compareTo(BigDecimal.ZERO) > 0 ? "增持" : "减持";
                sb.append(String.format("• 近期变动: %s %.0f股\n", direction, n.sharesChange().abs()));
            }
            sb.append("\n");
        }
        
        // 亮点
        if (!analysis.highlights().isEmpty()) {
            sb.append("【亮点】\n");
            for (String h : analysis.highlights()) {
                sb.append(h).append("\n");
            }
            sb.append("\n");
        }
        
        // 风险
        if (!analysis.risks().isEmpty()) {
            sb.append("【风险】\n");
            for (String r : analysis.risks()) {
                sb.append(r).append("\n");
            }
        }
        
        return sb.toString();
    }
    
    public record StockAnalysis(
        String code,
        String name,
        StockQuote quote,
        FinancialData financial,
        NorthboundHolding northbound,
        int score,
        String rating,
        List<String> highlights,
        List<String> risks
    ) {}
}
