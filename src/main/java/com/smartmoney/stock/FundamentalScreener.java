package com.smartmoney.stock;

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
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.concurrent.TimeUnit;

/**
 * 基本面变化筛选器
 * 
 * 全市场扫描，找出基本面转好的股票：
 * 1. 业绩拐点 - 由亏转盈
 * 2. 业绩加速 - 增速环比提升
 * 3. 预增/预盈公告
 * 4. 北向资金大幅加仓
 * 5. 机构调研增加
 */
public class FundamentalScreener {
    private static final Logger log = LoggerFactory.getLogger(FundamentalScreener.class);
    
    private final OkHttpClient httpClient;
    private final Gson gson;
    
    public FundamentalScreener() {
        this.httpClient = new OkHttpClient.Builder()
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .build();
        this.gson = new Gson();
    }
    
    /**
     * 筛选业绩预增股
     * 最新业绩预告显示大幅预增的股票
     */
    public List<PerformanceAlert> scanPerformanceForecasts() throws IOException {
        return scanPerformanceForecasts(7); // 默认7天
    }
    
    public List<PerformanceAlert> scanPerformanceForecasts(int days) throws IOException {
        log.info("Scanning performance forecasts (last {} days)...", days);
        
        // 计算日期范围
        LocalDate endDate = LocalDate.now();
        LocalDate startDate = endDate.minusDays(days);
        String dateFilter = String.format("(NOTICE_DATE>='%s')", 
            startDate.format(DateTimeFormatter.ISO_LOCAL_DATE));
        
        // 东方财富业绩预告接口
        String url = "https://datacenter.eastmoney.com/securities/api/data/get?" +
            "type=RPT_PUBLIC_OP_NEWPREDICT&sty=ALL&" +
            "filter=(PREDICT_FINANCE_CODE=\"003\")" + dateFilter + "&" +  // 年报预告
            "p=1&ps=200&sr=-1&st=NOTICE_DATE";
        
        Request request = new Request.Builder()
            .url(url)
            .header("User-Agent", "Mozilla/5.0")
            .build();
        
        List<PerformanceAlert> alerts = new ArrayList<>();
        
        try (Response response = httpClient.newCall(request).execute()) {
            if (!response.isSuccessful()) return alerts;
            
            JsonObject json = gson.fromJson(response.body().string(), JsonObject.class);
            if (!json.has("result") || json.get("result").isJsonNull()) return alerts;
            
            JsonArray data = json.getAsJsonObject("result").getAsJsonArray("data");
            if (data == null) return alerts;
            
            for (var elem : data) {
                JsonObject item = elem.getAsJsonObject();
                
                String code = safeGetString(item, "SECURITY_CODE");
                String name = safeGetString(item, "SECURITY_NAME_ABBR");
                String type = safeGetString(item, "PREDICT_TYPE");  // 预增/预盈/略增等
                BigDecimal changeMin = safeGetBigDecimal(item, "PREDICT_AMT_LOWER");
                BigDecimal changeMax = safeGetBigDecimal(item, "PREDICT_AMT_UPPER");
                String reason = safeGetString(item, "CHANGE_REASON_EXPLAIN");
                String noticeDate = safeGetString(item, "NOTICE_DATE");
                
                // 只要预增、预盈、略增、扭亏
                if (type != null && (type.contains("预增") || type.contains("预盈") || 
                    type.contains("扭亏") || type.contains("略增"))) {
                    
                    alerts.add(new PerformanceAlert(
                        code, name, type,
                        changeMin, changeMax,
                        reason,
                        noticeDate != null ? noticeDate.substring(0, 10) : "",
                        "业绩预告"
                    ));
                }
            }
        }
        
        log.info("Found {} performance forecasts", alerts.size());
        return alerts;
    }
    
    /**
     * 筛选业绩快报超预期
     */
    public List<PerformanceAlert> scanEarningsSurprise() throws IOException {
        return scanEarningsSurprise(7);
    }
    
    public List<PerformanceAlert> scanEarningsSurprise(int days) throws IOException {
        log.info("Scanning earnings surprises (last {} days)...", days);
        
        LocalDate endDate = LocalDate.now();
        LocalDate startDate = endDate.minusDays(days);
        String dateFilter = String.format("(NOTICE_DATE>='%s')", 
            startDate.format(DateTimeFormatter.ISO_LOCAL_DATE));
        
        String url = "https://datacenter.eastmoney.com/securities/api/data/get?" +
            "type=RPT_FCI_PERFORMANCEE&sty=ALL&" +
            "filter=" + dateFilter + "&" +
            "p=1&ps=200&sr=-1&st=NOTICE_DATE";
        
        Request request = new Request.Builder()
            .url(url)
            .header("User-Agent", "Mozilla/5.0")
            .build();
        
        List<PerformanceAlert> alerts = new ArrayList<>();
        
        try (Response response = httpClient.newCall(request).execute()) {
            if (!response.isSuccessful()) return alerts;
            
            JsonObject json = gson.fromJson(response.body().string(), JsonObject.class);
            if (!json.has("result") || json.get("result").isJsonNull()) return alerts;
            
            JsonArray data = json.getAsJsonObject("result").getAsJsonArray("data");
            if (data == null) return alerts;
            
            for (var elem : data) {
                JsonObject item = elem.getAsJsonObject();
                
                String code = safeGetString(item, "SECURITY_CODE");
                String name = safeGetString(item, "SECURITY_NAME_ABBR");
                BigDecimal profitGrowth = safeGetBigDecimal(item, "DJDYTZ_TBZ");  // 净利润同比
                BigDecimal revenueGrowth = safeGetBigDecimal(item, "YYSR_TBZ");   // 营收同比
                String noticeDate = safeGetString(item, "NOTICE_DATE");
                
                // 筛选增速 > 30% 的
                if (profitGrowth != null && profitGrowth.compareTo(new BigDecimal("30")) > 0) {
                    String type = profitGrowth.compareTo(new BigDecimal("100")) > 0 ? "业绩暴增" : "业绩高增";
                    
                    alerts.add(new PerformanceAlert(
                        code, name, type,
                        profitGrowth, profitGrowth,
                        String.format("净利润增长%.1f%%, 营收增长%.1f%%", 
                            profitGrowth, revenueGrowth != null ? revenueGrowth : BigDecimal.ZERO),
                        noticeDate != null ? noticeDate.substring(0, 10) : "",
                        "业绩快报"
                    ));
                }
            }
        }
        
        log.info("Found {} earnings surprises", alerts.size());
        return alerts;
    }
    
    /**
     * 筛选业绩拐点 - 由亏转盈或增速转正
     */
    public List<TurnaroundStock> scanTurnaround() throws IOException {
        return scanTurnaround(7);
    }
    
    public List<TurnaroundStock> scanTurnaround(int days) throws IOException {
        log.info("Scanning turnaround stocks (last {} days)...", days);
        
        LocalDate endDate = LocalDate.now();
        LocalDate startDate = endDate.minusDays(days);
        String dateFilter = String.format("(UPDATE_DATE>='%s')", 
            startDate.format(DateTimeFormatter.ISO_LOCAL_DATE));
        
        // 查询最近两期财报对比
        String url = "https://datacenter.eastmoney.com/securities/api/data/get?" +
            "type=RPT_LICO_FN_CPD&sty=ALL&" +
            "filter=(SECURITY_TYPE_CODE=\"058001001\")(TRADE_MARKET_CODE in (\"069001001001\",\"069001001002\",\"069001002001\"))" + dateFilter + "&" +
            "p=1&ps=300&sr=-1&st=UPDATE_DATE";
        
        Request request = new Request.Builder()
            .url(url)
            .header("User-Agent", "Mozilla/5.0")
            .build();
        
        List<TurnaroundStock> turnarounds = new ArrayList<>();
        
        try (Response response = httpClient.newCall(request).execute()) {
            if (!response.isSuccessful()) return turnarounds;
            
            JsonObject json = gson.fromJson(response.body().string(), JsonObject.class);
            if (!json.has("result") || json.get("result").isJsonNull()) return turnarounds;
            
            JsonArray data = json.getAsJsonObject("result").getAsJsonArray("data");
            if (data == null) return turnarounds;
            
            for (var elem : data) {
                JsonObject item = elem.getAsJsonObject();
                
                String code = safeGetString(item, "SECURITY_CODE");
                String name = safeGetString(item, "SECURITY_NAME_ABBR");
                BigDecimal currentProfit = safeGetBigDecimal(item, "PARENT_NETPROFIT");
                BigDecimal lastProfit = safeGetBigDecimal(item, "PARENT_NETPROFIT_LY");
                BigDecimal profitGrowth = safeGetBigDecimal(item, "NETPROFIT_YOY_RATIO");
                BigDecimal revenueGrowth = safeGetBigDecimal(item, "TOTAL_OPERATE_INCOME_YOY_RATIO");
                
                String turnaroundType = null;
                
                // 判断拐点类型
                if (lastProfit != null && currentProfit != null) {
                    if (lastProfit.compareTo(BigDecimal.ZERO) < 0 && 
                        currentProfit.compareTo(BigDecimal.ZERO) > 0) {
                        turnaroundType = "扭亏为盈";
                    }
                }
                
                if (turnaroundType == null && profitGrowth != null) {
                    if (profitGrowth.compareTo(new BigDecimal("100")) > 0) {
                        turnaroundType = "业绩翻倍";
                    } else if (profitGrowth.compareTo(new BigDecimal("50")) > 0) {
                        turnaroundType = "业绩大增";
                    }
                }
                
                if (turnaroundType != null) {
                    turnarounds.add(new TurnaroundStock(
                        code, name, turnaroundType,
                        currentProfit, lastProfit,
                        profitGrowth, revenueGrowth
                    ));
                }
            }
        }
        
        // 按增速排序
        turnarounds.sort((a, b) -> {
            if (a.profitGrowth() == null) return 1;
            if (b.profitGrowth() == null) return -1;
            return b.profitGrowth().compareTo(a.profitGrowth());
        });
        
        log.info("Found {} turnaround stocks", turnarounds.size());
        return turnarounds;
    }
    
    /**
     * 筛选北向资金大幅加仓
     */
    public List<NorthboundChange> scanNorthboundInflow() throws IOException {
        return scanNorthboundInflow(7);
    }
    
    public List<NorthboundChange> scanNorthboundInflow(int days) throws IOException {
        log.info("Scanning northbound inflow (last {} days)...", days);
        
        LocalDate endDate = LocalDate.now();
        LocalDate startDate = endDate.minusDays(days);
        String dateFilter = String.format("(HOLD_DATE>='%s')", 
            startDate.format(DateTimeFormatter.ISO_LOCAL_DATE));
        
        String url = "https://datacenter.eastmoney.com/securities/api/data/get?" +
            "type=RPT_MUTUAL_HOLDSTOCKNORTH_STA&sty=ALL&" +
            "filter=" + dateFilter + "&" +
            "p=1&ps=200&sr=-1&st=ADD_SHARES_AMP";  // 按增持比例排序
        
        Request request = new Request.Builder()
            .url(url)
            .header("User-Agent", "Mozilla/5.0")
            .build();
        
        List<NorthboundChange> changes = new ArrayList<>();
        
        try (Response response = httpClient.newCall(request).execute()) {
            if (!response.isSuccessful()) return changes;
            
            JsonObject json = gson.fromJson(response.body().string(), JsonObject.class);
            if (!json.has("result") || json.get("result").isJsonNull()) return changes;
            
            JsonArray data = json.getAsJsonObject("result").getAsJsonArray("data");
            if (data == null) return changes;
            
            for (var elem : data) {
                JsonObject item = elem.getAsJsonObject();
                
                String code = safeGetString(item, "SECURITY_CODE");
                String name = safeGetString(item, "SECURITY_NAME_ABBR");
                BigDecimal holdRatio = safeGetBigDecimal(item, "TOTAL_RATIO");
                BigDecimal addShares = safeGetBigDecimal(item, "ADD_SHARES");
                BigDecimal addSharesAmp = safeGetBigDecimal(item, "ADD_SHARES_AMP");  // 增持幅度%
                BigDecimal holdMarketValue = safeGetBigDecimal(item, "HOLD_MARKET_CAP");
                
                // 筛选增持幅度 > 5% 的
                if (addSharesAmp != null && addSharesAmp.compareTo(new BigDecimal("5")) > 0) {
                    changes.add(new NorthboundChange(
                        code, name,
                        holdRatio, addShares, addSharesAmp, holdMarketValue
                    ));
                }
            }
        }
        
        log.info("Found {} northbound inflows", changes.size());
        return changes;
    }
    
    /**
     * 综合筛选报告（默认7天）
     */
    public ScreeningReport generateReport() throws IOException {
        return generateReport(7);
    }
    
    /**
     * 综合筛选报告（指定天数）
     */
    public ScreeningReport generateReport(int days) throws IOException {
        log.info("Generating screening report for last {} days...", days);
        
        List<PerformanceAlert> forecasts = scanPerformanceForecasts(days);
        List<PerformanceAlert> surprises = scanEarningsSurprise(days);
        List<TurnaroundStock> turnarounds = scanTurnaround(days);
        List<NorthboundChange> northbound = scanNorthboundInflow(days);
        
        return new ScreeningReport(days, forecasts, surprises, turnarounds, northbound);
    }
    
    private String safeGetString(JsonObject obj, String field) {
        if (!obj.has(field) || obj.get(field).isJsonNull()) return null;
        return obj.get(field).getAsString();
    }
    
    private BigDecimal safeGetBigDecimal(JsonObject obj, String field) {
        if (!obj.has(field) || obj.get(field).isJsonNull()) return null;
        try {
            return new BigDecimal(obj.get(field).getAsString());
        } catch (Exception e) {
            return null;
        }
    }
    
    // 记录类
    public record PerformanceAlert(
        String code,
        String name,
        String type,
        BigDecimal changeMin,
        BigDecimal changeMax,
        String reason,
        String noticeDate,
        String source
    ) {
        public String toTelegram() {
            StringBuilder sb = new StringBuilder();
            sb.append(String.format("📢 %s (%s)\n", name, code));
            sb.append(String.format("   类型: %s\n", type));
            if (changeMin != null && changeMax != null) {
                if (changeMin.equals(changeMax)) {
                    sb.append(String.format("   变动: %.0f%%\n", changeMin));
                } else {
                    sb.append(String.format("   变动: %.0f%% ~ %.0f%%\n", changeMin, changeMax));
                }
            }
            if (reason != null && reason.length() < 100) {
                sb.append(String.format("   原因: %s\n", reason));
            }
            return sb.toString();
        }
    }
    
    public record TurnaroundStock(
        String code,
        String name,
        String turnaroundType,
        BigDecimal currentProfit,
        BigDecimal lastProfit,
        BigDecimal profitGrowth,
        BigDecimal revenueGrowth
    ) {
        public String toTelegram() {
            StringBuilder sb = new StringBuilder();
            sb.append(String.format("🔄 %s (%s) - %s\n", name, code, turnaroundType));
            if (profitGrowth != null) {
                sb.append(String.format("   净利润增长: %+.1f%%\n", profitGrowth));
            }
            if (revenueGrowth != null) {
                sb.append(String.format("   营收增长: %+.1f%%\n", revenueGrowth));
            }
            return sb.toString();
        }
    }
    
    public record NorthboundChange(
        String code,
        String name,
        BigDecimal holdRatio,
        BigDecimal addShares,
        BigDecimal addSharesAmp,
        BigDecimal holdMarketValue
    ) {
        public String toTelegram() {
            StringBuilder sb = new StringBuilder();
            sb.append(String.format("🌏 %s (%s)\n", name, code));
            if (addSharesAmp != null) {
                sb.append(String.format("   增持幅度: +%.1f%%\n", addSharesAmp));
            }
            if (holdRatio != null) {
                sb.append(String.format("   持股比例: %.2f%%\n", holdRatio));
            }
            return sb.toString();
        }
    }
    
    public record ScreeningReport(
        int days,
        List<PerformanceAlert> forecasts,
        List<PerformanceAlert> surprises,
        List<TurnaroundStock> turnarounds,
        List<NorthboundChange> northbound
    ) {
        public String toTelegram() {
            StringBuilder sb = new StringBuilder();
            sb.append("📊 A股基本面变化扫描 (近").append(days).append("天)\n");
            sb.append("========================\n\n");
            
            // 业绩预告
            if (!forecasts.isEmpty()) {
                sb.append("📢 业绩预增/扭亏 (").append(forecasts.size()).append("只)\n");
                sb.append("-------------------\n");
                for (var alert : forecasts.stream().limit(10).toList()) {
                    sb.append(alert.toTelegram());
                }
                sb.append("\n");
            }
            
            // 业绩快报超预期
            if (!surprises.isEmpty()) {
                sb.append("💹 业绩快报超预期 (").append(surprises.size()).append("只)\n");
                sb.append("-------------------\n");
                for (var alert : surprises.stream().limit(10).toList()) {
                    sb.append(alert.toTelegram());
                }
                sb.append("\n");
            }
            
            // 业绩拐点
            if (!turnarounds.isEmpty()) {
                sb.append("🔄 业绩拐点 (").append(turnarounds.size()).append("只)\n");
                sb.append("-------------------\n");
                for (var stock : turnarounds.stream().limit(10).toList()) {
                    sb.append(stock.toTelegram());
                }
                sb.append("\n");
            }
            
            // 北向资金加仓
            if (!northbound.isEmpty()) {
                sb.append("🌏 北向大幅加仓 (").append(northbound.size()).append("只)\n");
                sb.append("-------------------\n");
                for (var change : northbound.stream().limit(10).toList()) {
                    sb.append(change.toTelegram());
                }
                sb.append("\n");
            }
            
            if (forecasts.isEmpty() && surprises.isEmpty() && 
                turnarounds.isEmpty() && northbound.isEmpty()) {
                sb.append("暂无显著基本面变化\n");
            }
            
            return sb.toString();
        }
    }
}
