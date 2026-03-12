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
 * A股数据客户端
 * 
 * 数据源：
 * - 东方财富 API（免费）
 * - 同花顺 API
 * - AkShare（Python，需要桥接）
 */
public class AStockClient {
    private static final Logger log = LoggerFactory.getLogger(AStockClient.class);
    
    private final OkHttpClient httpClient;
    private final Gson gson;
    
    // 东方财富 API
    private static final String EASTMONEY_QUOTE_API = "https://push2.eastmoney.com/api/qt/clist/get";
    private static final String EASTMONEY_KLINE_API = "https://push2his.eastmoney.com/api/qt/stock/kline/get";
    private static final String EASTMONEY_FINANCE_API = "https://datacenter.eastmoney.com/securities/api/data/get";
    
    public AStockClient() {
        this.httpClient = new OkHttpClient.Builder()
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .build();
        this.gson = new Gson();
    }
    
    /**
     * 获取股票实时行情
     */
    public StockQuote getQuote(String code) throws IOException {
        // 判断市场（6开头上海，0/3开头深圳）
        String market = code.startsWith("6") ? "1" : "0";
        String secid = market + "." + code;
        
        String url = String.format(
            "https://push2.eastmoney.com/api/qt/stock/get?secid=%s&fields=f43,f44,f45,f46,f47,f48,f50,f51,f52,f57,f58,f60,f116,f117,f162,f167,f168,f169,f170",
            secid
        );
        
        Request request = new Request.Builder()
            .url(url)
            .header("User-Agent", "Mozilla/5.0")
            .build();
        
        try (Response response = httpClient.newCall(request).execute()) {
            if (!response.isSuccessful()) {
                throw new IOException("Failed to get quote: " + response.code());
            }
            
            JsonObject json = gson.fromJson(response.body().string(), JsonObject.class);
            JsonObject data = json.getAsJsonObject("data");
            
            if (data == null) return null;
            
            return new StockQuote(
                code,
                data.has("f58") ? data.get("f58").getAsString() : code,
                safeGetDecimal(data, "f43", 100),  // 最新价
                safeGetDecimal(data, "f170", 100), // 涨跌幅
                safeGetDecimal(data, "f47", 100),  // 成交量（手）
                safeGetDecimal(data, "f48", 10000), // 成交额（万）
                safeGetDecimal(data, "f116", 100000000), // 总市值（亿）
                safeGetDecimal(data, "f117", 100000000), // 流通市值（亿）
                safeGetDecimal(data, "f162", 100), // 市盈率
                safeGetDecimal(data, "f167", 100)  // 市净率
            );
        }
    }
    
    /**
     * 获取财务数据
     */
    public FinancialData getFinancialData(String code) throws IOException {
        String market = code.startsWith("6") ? "SH" : "SZ";
        String symbol = market + code;
        
        // 获取主要财务指标
        String url = String.format(
            "https://datacenter.eastmoney.com/securities/api/data/get?type=RPT_F10_FINANCE_MAINFINADATA&sty=ALL&filter=(SECURITY_CODE=\"%s\")&p=1&ps=4&sr=-1&st=REPORT_DATE",
            code
        );
        
        Request request = new Request.Builder()
            .url(url)
            .header("User-Agent", "Mozilla/5.0")
            .build();
        
        try (Response response = httpClient.newCall(request).execute()) {
            if (!response.isSuccessful()) {
                log.warn("Failed to get financial data: {}", response.code());
                return null;
            }
            
            JsonObject json = gson.fromJson(response.body().string(), JsonObject.class);
            
            if (!json.has("result") || json.get("result").isJsonNull()) {
                return null;
            }
            
            JsonObject result = json.getAsJsonObject("result");
            JsonArray data = result.getAsJsonArray("data");
            
            if (data == null || data.isEmpty()) return null;
            
            // 获取最新一期数据
            JsonObject latest = data.get(0).getAsJsonObject();
            
            // 获取上一期数据用于对比
            JsonObject previous = data.size() > 1 ? data.get(1).getAsJsonObject() : null;
            
            BigDecimal revenue = safeGetBigDecimal(latest, "TOTAL_OPERATE_INCOME");
            BigDecimal netProfit = safeGetBigDecimal(latest, "PARENT_NETPROFIT");
            BigDecimal roe = safeGetBigDecimal(latest, "ROE_WEIGHT");
            BigDecimal grossMargin = safeGetBigDecimal(latest, "GROSS_PROFIT_RATIO");
            
            BigDecimal revenueGrowth = null;
            BigDecimal profitGrowth = null;
            
            if (previous != null) {
                BigDecimal prevRevenue = safeGetBigDecimal(previous, "TOTAL_OPERATE_INCOME");
                BigDecimal prevProfit = safeGetBigDecimal(previous, "PARENT_NETPROFIT");
                
                if (prevRevenue != null && prevRevenue.compareTo(BigDecimal.ZERO) != 0) {
                    revenueGrowth = revenue.subtract(prevRevenue)
                        .divide(prevRevenue.abs(), 4, RoundingMode.HALF_UP)
                        .multiply(new BigDecimal("100"));
                }
                
                if (prevProfit != null && prevProfit.compareTo(BigDecimal.ZERO) != 0) {
                    profitGrowth = netProfit.subtract(prevProfit)
                        .divide(prevProfit.abs(), 4, RoundingMode.HALF_UP)
                        .multiply(new BigDecimal("100"));
                }
            }
            
            String reportDate = latest.has("REPORT_DATE") 
                ? latest.get("REPORT_DATE").getAsString().substring(0, 10)
                : "";
            
            return new FinancialData(
                code,
                reportDate,
                revenue,
                netProfit,
                roe,
                grossMargin,
                revenueGrowth,
                profitGrowth
            );
        }
    }
    
    /**
     * 获取北向资金持股数据
     */
    public NorthboundHolding getNorthboundHolding(String code) throws IOException {
        String url = String.format(
            "https://datacenter.eastmoney.com/securities/api/data/get?type=RPT_MUTUAL_HOLDSTOCKNORTH_STA&sty=ALL&filter=(SECURITY_CODE=\"%s\")&p=1&ps=5&sr=-1&st=HOLD_DATE",
            code
        );
        
        Request request = new Request.Builder()
            .url(url)
            .header("User-Agent", "Mozilla/5.0")
            .build();
        
        try (Response response = httpClient.newCall(request).execute()) {
            if (!response.isSuccessful()) return null;
            
            JsonObject json = gson.fromJson(response.body().string(), JsonObject.class);
            
            if (!json.has("result") || json.get("result").isJsonNull()) return null;
            
            JsonObject result = json.getAsJsonObject("result");
            JsonArray data = result.getAsJsonArray("data");
            
            if (data == null || data.isEmpty()) return null;
            
            JsonObject latest = data.get(0).getAsJsonObject();
            JsonObject previous = data.size() > 1 ? data.get(1).getAsJsonObject() : null;
            
            BigDecimal holdShares = safeGetBigDecimal(latest, "HOLD_SHARES");
            BigDecimal holdMarketValue = safeGetBigDecimal(latest, "HOLD_MARKET_CAP");
            BigDecimal holdRatio = safeGetBigDecimal(latest, "TOTAL_RATIO");
            
            BigDecimal sharesChange = null;
            if (previous != null) {
                BigDecimal prevShares = safeGetBigDecimal(previous, "HOLD_SHARES");
                if (prevShares != null) {
                    sharesChange = holdShares.subtract(prevShares);
                }
            }
            
            return new NorthboundHolding(
                code,
                holdShares,
                holdMarketValue,
                holdRatio,
                sharesChange
            );
        }
    }
    
    /**
     * 获取涨幅榜（用于筛选活跃股票）
     */
    public List<StockQuote> getTopGainers(int limit) throws IOException {
        String url = String.format(
            "%s?pn=1&pz=%d&po=1&np=1&fltt=2&invt=2&fid=f3&fs=m:0+t:6,m:0+t:80,m:1+t:2,m:1+t:23&fields=f2,f3,f4,f5,f6,f7,f12,f14,f15,f16,f17,f18",
            EASTMONEY_QUOTE_API, limit
        );
        
        return fetchStockList(url);
    }
    
    /**
     * 获取成交额榜
     */
    public List<StockQuote> getTopVolume(int limit) throws IOException {
        String url = String.format(
            "%s?pn=1&pz=%d&po=1&np=1&fltt=2&invt=2&fid=f6&fs=m:0+t:6,m:0+t:80,m:1+t:2,m:1+t:23&fields=f2,f3,f4,f5,f6,f7,f12,f14,f15,f16,f17,f18",
            EASTMONEY_QUOTE_API, limit
        );
        
        return fetchStockList(url);
    }
    
    private List<StockQuote> fetchStockList(String url) throws IOException {
        Request request = new Request.Builder()
            .url(url)
            .header("User-Agent", "Mozilla/5.0")
            .build();
        
        List<StockQuote> stocks = new ArrayList<>();
        
        try (Response response = httpClient.newCall(request).execute()) {
            if (!response.isSuccessful()) return stocks;
            
            JsonObject json = gson.fromJson(response.body().string(), JsonObject.class);
            JsonObject data = json.getAsJsonObject("data");
            
            if (data == null || !data.has("diff")) return stocks;
            
            JsonArray diff = data.getAsJsonArray("diff");
            
            for (var elem : diff) {
                JsonObject stock = elem.getAsJsonObject();
                
                stocks.add(new StockQuote(
                    stock.get("f12").getAsString(),
                    stock.get("f14").getAsString(),
                    safeGetDecimal(stock, "f2", 100),
                    safeGetDecimal(stock, "f3", 100),
                    safeGetDecimal(stock, "f5", 1),
                    safeGetDecimal(stock, "f6", 10000),
                    null, null, null, null
                ));
            }
        }
        
        return stocks;
    }
    
    private BigDecimal safeGetDecimal(JsonObject obj, String field, double divisor) {
        if (!obj.has(field) || obj.get(field).isJsonNull()) return null;
        try {
            return new BigDecimal(obj.get(field).getAsString())
                .divide(new BigDecimal(divisor), 2, RoundingMode.HALF_UP);
        } catch (Exception e) {
            return null;
        }
    }
    
    private BigDecimal safeGetBigDecimal(JsonObject obj, String field) {
        if (!obj.has(field) || obj.get(field).isJsonNull()) return null;
        try {
            return new BigDecimal(obj.get(field).getAsString());
        } catch (Exception e) {
            return null;
        }
    }
    
    public record StockQuote(
        String code,
        String name,
        BigDecimal price,
        BigDecimal changePercent,
        BigDecimal volume,        // 成交量（手）
        BigDecimal amount,        // 成交额（万）
        BigDecimal marketCap,     // 总市值（亿）
        BigDecimal floatMarketCap,// 流通市值（亿）
        BigDecimal pe,            // 市盈率
        BigDecimal pb             // 市净率
    ) {}
    
    public record FinancialData(
        String code,
        String reportDate,
        BigDecimal revenue,       // 营收
        BigDecimal netProfit,     // 归母净利润
        BigDecimal roe,           // ROE
        BigDecimal grossMargin,   // 毛利率
        BigDecimal revenueGrowth, // 营收同比增长
        BigDecimal profitGrowth   // 净利润同比增长
    ) {}
    
    public record NorthboundHolding(
        String code,
        BigDecimal holdShares,      // 持股数量
        BigDecimal holdMarketValue, // 持股市值
        BigDecimal holdRatio,       // 持股比例
        BigDecimal sharesChange     // 持股变动
    ) {}
}
