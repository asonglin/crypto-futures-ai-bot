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
 * 市场活动筛选器
 * 
 * 监控：
 * 1. 龙虎榜 - 机构、游资动向
 * 2. 大宗交易 - 折价/溢价交易
 * 3. 融资融券 - 杠杆资金动向
 */
public class MarketActivityScreener {
    private static final Logger log = LoggerFactory.getLogger(MarketActivityScreener.class);
    
    private final OkHttpClient httpClient;
    private final Gson gson;
    
    public MarketActivityScreener() {
        this.httpClient = new OkHttpClient.Builder()
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .build();
        this.gson = new Gson();
    }
    
    // ==================== 龙虎榜 ====================
    
    /**
     * 获取龙虎榜数据
     * 机构净买入、游资活跃
     */
    public List<DragonTigerItem> scanDragonTiger(int days) throws IOException {
        log.info("Scanning dragon-tiger list (last {} days)...", days);
        
        LocalDate endDate = LocalDate.now();
        LocalDate startDate = endDate.minusDays(days);
        
        String url = String.format(
            "https://datacenter.eastmoney.com/securities/api/data/get?" +
            "type=RPT_DAILYBILLBOARD_DETAILSNEW&sty=ALL&" +
            "filter=(TRADE_DATE>='%s')&" +
            "p=1&ps=200&sr=-1&st=TRADE_DATE",
            startDate.format(DateTimeFormatter.ISO_LOCAL_DATE)
        );
        
        Request request = new Request.Builder()
            .url(url)
            .header("User-Agent", "Mozilla/5.0")
            .build();
        
        List<DragonTigerItem> items = new ArrayList<>();
        
        try (Response response = httpClient.newCall(request).execute()) {
            if (!response.isSuccessful()) return items;
            
            JsonObject json = gson.fromJson(response.body().string(), JsonObject.class);
            if (!json.has("result") || json.get("result").isJsonNull()) return items;
            
            JsonArray data = json.getAsJsonObject("result").getAsJsonArray("data");
            if (data == null) return items;
            
            for (var elem : data) {
                JsonObject item = elem.getAsJsonObject();
                
                String code = safeGetString(item, "SECURITY_CODE");
                String name = safeGetString(item, "SECURITY_NAME_ABBR");
                String tradeDate = safeGetString(item, "TRADE_DATE");
                String reason = safeGetString(item, "EXPLAIN");  // 上榜原因
                BigDecimal closePrice = safeGetBigDecimal(item, "CLOSE_PRICE");
                BigDecimal changePercent = safeGetBigDecimal(item, "CHANGE_RATE");
                BigDecimal netBuy = safeGetBigDecimal(item, "NET_BUY_AMT");  // 净买入
                BigDecimal buyAmt = safeGetBigDecimal(item, "BUY_AMT");
                BigDecimal sellAmt = safeGetBigDecimal(item, "SELL_AMT");
                BigDecimal accNetBuy = safeGetBigDecimal(item, "ACCUM_AMOUNT");  // 累计净买入
                
                // 判断是否有机构参与
                boolean hasInstitution = reason != null && reason.contains("机构");
                
                items.add(new DragonTigerItem(
                    code, name,
                    tradeDate != null ? tradeDate.substring(0, 10) : "",
                    reason,
                    closePrice, changePercent,
                    netBuy, buyAmt, sellAmt, accNetBuy,
                    hasInstitution
                ));
            }
        }
        
        // 按净买入排序
        items.sort((a, b) -> {
            if (a.netBuy() == null) return 1;
            if (b.netBuy() == null) return -1;
            return b.netBuy().compareTo(a.netBuy());
        });
        
        log.info("Found {} dragon-tiger items", items.size());
        return items;
    }
    
    /**
     * 筛选机构净买入的股票
     */
    public List<DragonTigerItem> filterInstitutionBuy(List<DragonTigerItem> items) {
        return items.stream()
            .filter(i -> i.hasInstitution() && i.netBuy() != null && 
                        i.netBuy().compareTo(BigDecimal.ZERO) > 0)
            .toList();
    }
    
    // ==================== 大宗交易 ====================
    
    /**
     * 获取大宗交易数据
     */
    public List<BlockTradeItem> scanBlockTrades(int days) throws IOException {
        log.info("Scanning block trades (last {} days)...", days);
        
        LocalDate endDate = LocalDate.now();
        LocalDate startDate = endDate.minusDays(days);
        
        String url = String.format(
            "https://datacenter.eastmoney.com/securities/api/data/get?" +
            "type=RPT_BLOCKTRADE_STA&sty=ALL&" +
            "filter=(TRADE_DATE>='%s')&" +
            "p=1&ps=200&sr=-1&st=TRADE_DATE",
            startDate.format(DateTimeFormatter.ISO_LOCAL_DATE)
        );
        
        Request request = new Request.Builder()
            .url(url)
            .header("User-Agent", "Mozilla/5.0")
            .build();
        
        List<BlockTradeItem> items = new ArrayList<>();
        
        try (Response response = httpClient.newCall(request).execute()) {
            if (!response.isSuccessful()) return items;
            
            JsonObject json = gson.fromJson(response.body().string(), JsonObject.class);
            if (!json.has("result") || json.get("result").isJsonNull()) return items;
            
            JsonArray data = json.getAsJsonObject("result").getAsJsonArray("data");
            if (data == null) return items;
            
            for (var elem : data) {
                JsonObject item = elem.getAsJsonObject();
                
                String code = safeGetString(item, "SECURITY_CODE");
                String name = safeGetString(item, "SECURITY_NAME_ABBR");
                String tradeDate = safeGetString(item, "TRADE_DATE");
                BigDecimal tradePrice = safeGetBigDecimal(item, "TRADE_PRICE");
                BigDecimal closePrice = safeGetBigDecimal(item, "CLOSE_PRICE");
                BigDecimal tradeVolume = safeGetBigDecimal(item, "TRADE_VOLUME");
                BigDecimal tradeAmount = safeGetBigDecimal(item, "TRADE_AMOUNT");
                BigDecimal premium = safeGetBigDecimal(item, "PREMIUM_RATIO");  // 溢价率
                
                // 计算溢价率（如果API没返回）
                if (premium == null && tradePrice != null && closePrice != null && 
                    closePrice.compareTo(BigDecimal.ZERO) != 0) {
                    premium = tradePrice.subtract(closePrice)
                        .divide(closePrice, 4, RoundingMode.HALF_UP)
                        .multiply(new BigDecimal("100"));
                }
                
                items.add(new BlockTradeItem(
                    code, name,
                    tradeDate != null ? tradeDate.substring(0, 10) : "",
                    tradePrice, closePrice,
                    tradeVolume, tradeAmount,
                    premium
                ));
            }
        }
        
        log.info("Found {} block trades", items.size());
        return items;
    }
    
    /**
     * 筛选溢价大宗交易（看好信号）
     */
    public List<BlockTradeItem> filterPremiumTrades(List<BlockTradeItem> items) {
        return items.stream()
            .filter(i -> i.premium() != null && i.premium().compareTo(BigDecimal.ZERO) > 0)
            .sorted((a, b) -> b.premium().compareTo(a.premium()))
            .toList();
    }
    
    /**
     * 筛选大幅折价交易（可能有问题或被低估）
     */
    public List<BlockTradeItem> filterDiscountTrades(List<BlockTradeItem> items) {
        return items.stream()
            .filter(i -> i.premium() != null && i.premium().compareTo(new BigDecimal("-5")) < 0)
            .sorted((a, b) -> a.premium().compareTo(b.premium()))
            .toList();
    }
    
    // ==================== 融资融券 ====================
    
    /**
     * 获取融资融券数据
     */
    public List<MarginTradeItem> scanMarginTrades(int days) throws IOException {
        log.info("Scanning margin trades (last {} days)...", days);
        
        LocalDate endDate = LocalDate.now();
        LocalDate startDate = endDate.minusDays(days);
        
        String url = String.format(
            "https://datacenter.eastmoney.com/securities/api/data/get?" +
            "type=RPT_MARGIN_TRADE_ALL&sty=ALL&" +
            "filter=(DATE>='%s')&" +
            "p=1&ps=200&sr=-1&st=RZJME",  // 按融资净买入排序
            startDate.format(DateTimeFormatter.ISO_LOCAL_DATE)
        );
        
        Request request = new Request.Builder()
            .url(url)
            .header("User-Agent", "Mozilla/5.0")
            .build();
        
        List<MarginTradeItem> items = new ArrayList<>();
        
        try (Response response = httpClient.newCall(request).execute()) {
            if (!response.isSuccessful()) return items;
            
            JsonObject json = gson.fromJson(response.body().string(), JsonObject.class);
            if (!json.has("result") || json.get("result").isJsonNull()) return items;
            
            JsonArray data = json.getAsJsonObject("result").getAsJsonArray("data");
            if (data == null) return items;
            
            for (var elem : data) {
                JsonObject item = elem.getAsJsonObject();
                
                String code = safeGetString(item, "SCODE");
                String name = safeGetString(item, "SECNAME");
                String tradeDate = safeGetString(item, "DATE");
                BigDecimal rzye = safeGetBigDecimal(item, "RZYE");      // 融资余额
                BigDecimal rzmre = safeGetBigDecimal(item, "RZMRE");    // 融资买入额
                BigDecimal rzjme = safeGetBigDecimal(item, "RZJME");    // 融资净买入
                BigDecimal rqye = safeGetBigDecimal(item, "RQYE");      // 融券余额
                BigDecimal rqmcl = safeGetBigDecimal(item, "RQMCL");    // 融券卖出量
                BigDecimal rzrqye = safeGetBigDecimal(item, "RZRQYE");  // 融资融券余额
                
                items.add(new MarginTradeItem(
                    code, name,
                    tradeDate != null ? tradeDate.substring(0, 10) : "",
                    rzye, rzmre, rzjme,
                    rqye, rqmcl, rzrqye
                ));
            }
        }
        
        // 按融资净买入排序
        items.sort((a, b) -> {
            if (a.rzjme() == null) return 1;
            if (b.rzjme() == null) return -1;
            return b.rzjme().compareTo(a.rzjme());
        });
        
        log.info("Found {} margin trade items", items.size());
        return items;
    }
    
    /**
     * 筛选融资大幅净买入（杠杆资金看多）
     */
    public List<MarginTradeItem> filterMarginNetBuy(List<MarginTradeItem> items, BigDecimal threshold) {
        return items.stream()
            .filter(i -> i.rzjme() != null && i.rzjme().compareTo(threshold) > 0)
            .toList();
    }
    
    // ==================== 综合报告 ====================
    
    /**
     * 生成市场活动报告
     */
    public ActivityReport generateReport(int days) throws IOException {
        List<DragonTigerItem> dragonTiger = scanDragonTiger(days);
        List<BlockTradeItem> blockTrades = scanBlockTrades(days);
        List<MarginTradeItem> marginTrades = scanMarginTrades(days);
        
        return new ActivityReport(
            days,
            dragonTiger,
            filterInstitutionBuy(dragonTiger),
            blockTrades,
            filterPremiumTrades(blockTrades),
            marginTrades,
            filterMarginNetBuy(marginTrades, new BigDecimal("10000000")) // 1000万以上
        );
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
    
    // ==================== 记录类 ====================
    
    public record DragonTigerItem(
        String code,
        String name,
        String tradeDate,
        String reason,
        BigDecimal closePrice,
        BigDecimal changePercent,
        BigDecimal netBuy,
        BigDecimal buyAmt,
        BigDecimal sellAmt,
        BigDecimal accNetBuy,
        boolean hasInstitution
    ) {
        public String brief() {
            StringBuilder sb = new StringBuilder();
            sb.append(String.format("%s (%s)", name, code));
            if (changePercent != null) {
                sb.append(String.format(" %+.1f%%", changePercent));
            }
            if (netBuy != null) {
                sb.append(String.format(" 净买%.0f万", netBuy.divide(new BigDecimal("10000"), 0, RoundingMode.HALF_UP)));
            }
            if (hasInstitution) {
                sb.append(" [机构]");
            }
            return sb.toString();
        }
    }
    
    public record BlockTradeItem(
        String code,
        String name,
        String tradeDate,
        BigDecimal tradePrice,
        BigDecimal closePrice,
        BigDecimal tradeVolume,
        BigDecimal tradeAmount,
        BigDecimal premium
    ) {
        public String brief() {
            StringBuilder sb = new StringBuilder();
            sb.append(String.format("%s (%s)", name, code));
            if (tradeAmount != null) {
                sb.append(String.format(" %.0f万", tradeAmount.divide(new BigDecimal("10000"), 0, RoundingMode.HALF_UP)));
            }
            if (premium != null) {
                sb.append(String.format(" %s%.1f%%", premium.compareTo(BigDecimal.ZERO) > 0 ? "溢价" : "折价", premium.abs()));
            }
            return sb.toString();
        }
    }
    
    public record MarginTradeItem(
        String code,
        String name,
        String tradeDate,
        BigDecimal rzye,    // 融资余额
        BigDecimal rzmre,   // 融资买入额
        BigDecimal rzjme,   // 融资净买入
        BigDecimal rqye,    // 融券余额
        BigDecimal rqmcl,   // 融券卖出量
        BigDecimal rzrqye   // 融资融券余额
    ) {
        public String brief() {
            StringBuilder sb = new StringBuilder();
            sb.append(String.format("%s (%s)", name, code));
            if (rzjme != null) {
                sb.append(String.format(" 融资净买%.0f万", rzjme.divide(new BigDecimal("10000"), 0, RoundingMode.HALF_UP)));
            }
            return sb.toString();
        }
    }
    
    public record ActivityReport(
        int days,
        List<DragonTigerItem> allDragonTiger,
        List<DragonTigerItem> institutionBuy,
        List<BlockTradeItem> allBlockTrades,
        List<BlockTradeItem> premiumTrades,
        List<MarginTradeItem> allMarginTrades,
        List<MarginTradeItem> marginNetBuy
    ) {
        public String toTelegram() {
            StringBuilder sb = new StringBuilder();
            sb.append("🎯 A股市场活动监控 (近").append(days).append("天)\n");
            sb.append("==========================\n\n");
            
            // 龙虎榜 - 机构买入
            sb.append("🐉 龙虎榜机构净买入 (").append(institutionBuy.size()).append("只)\n");
            sb.append("--------------------------\n");
            if (institutionBuy.isEmpty()) {
                sb.append("暂无机构大额买入\n");
            } else {
                for (var item : institutionBuy.stream().limit(10).toList()) {
                    sb.append("• ").append(item.brief()).append("\n");
                }
            }
            sb.append("\n");
            
            // 大宗交易 - 溢价
            sb.append("📦 大宗交易溢价成交 (").append(premiumTrades.size()).append("笔)\n");
            sb.append("--------------------------\n");
            if (premiumTrades.isEmpty()) {
                sb.append("暂无溢价大宗交易\n");
            } else {
                for (var item : premiumTrades.stream().limit(10).toList()) {
                    sb.append("• ").append(item.brief()).append("\n");
                }
            }
            sb.append("\n");
            
            // 融资净买入
            sb.append("💳 融资大额净买入 (").append(marginNetBuy.size()).append("只)\n");
            sb.append("--------------------------\n");
            if (marginNetBuy.isEmpty()) {
                sb.append("暂无大额融资买入\n");
            } else {
                for (var item : marginNetBuy.stream().limit(10).toList()) {
                    sb.append("• ").append(item.brief()).append("\n");
                }
            }
            
            return sb.toString();
        }
    }
}
