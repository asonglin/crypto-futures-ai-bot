package com.smartmoney.client;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.smartmoney.model.Transaction;
import com.smartmoney.model.Transaction.TransactionType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * Etherscan API client for fetching transaction data
 */
public class EtherscanClient {
    private static final Logger log = LoggerFactory.getLogger(EtherscanClient.class);
    private static final BigDecimal WEI_TO_ETH = new BigDecimal("1000000000000000000");
    
    private final OkHttpClient httpClient;
    private final Gson gson;
    private final String apiKey;
    private final String baseUrl;
    
    public EtherscanClient(String apiKey, String baseUrl) {
        this.apiKey = apiKey;
        this.baseUrl = baseUrl;
        this.httpClient = new OkHttpClient.Builder()
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .build();
        this.gson = new Gson();
    }
    
    /**
     * Get normal (ETH) transactions for a wallet (V2 API)
     */
    public List<Transaction> getNormalTransactions(String walletAddress, long startBlock, long endBlock) 
            throws IOException, InterruptedException {
        // V2 API format
        String url = String.format(
            "https://api.etherscan.io/v2/api?chainid=1&module=account&action=txlist&address=%s&startblock=%d&endblock=%d&sort=desc&apikey=%s",
            walletAddress, startBlock, endBlock, apiKey
        );
        
        return fetchTransactions(url, walletAddress, false);
    }
    
    /**
     * Get ERC20 token transfers for a wallet (V2 API)
     */
    public List<Transaction> getTokenTransfers(String walletAddress, long startBlock, long endBlock) 
            throws IOException, InterruptedException {
        // V2 API format
        String url = String.format(
            "https://api.etherscan.io/v2/api?chainid=1&module=account&action=tokentx&address=%s&startblock=%d&endblock=%d&sort=desc&apikey=%s",
            walletAddress, startBlock, endBlock, apiKey
        );
        
        return fetchTransactions(url, walletAddress, true);
    }
    
    /**
     * Get current block number (V2 API)
     */
    public long getCurrentBlockNumber() throws IOException {
        String url = String.format(
            "https://api.etherscan.io/v2/api?chainid=1&module=proxy&action=eth_blockNumber&apikey=%s",
            apiKey
        );
        
        Request request = new Request.Builder().url(url).build();
        try (Response response = httpClient.newCall(request).execute()) {
            if (!response.isSuccessful()) {
                throw new IOException("Failed to get block number: " + response.code());
            }
            
            JsonObject json = gson.fromJson(response.body().string(), JsonObject.class);
            String hexBlock = json.get("result").getAsString();
            return Long.parseLong(hexBlock.substring(2), 16);
        }
    }
    
    /**
     * Get block number at a specific timestamp (V2 API)
     */
    public long getBlockByTimestamp(long timestamp, String closest) throws IOException {
        String url = String.format(
            "https://api.etherscan.io/v2/api?chainid=1&module=block&action=getblocknobytime&timestamp=%d&closest=%s&apikey=%s",
            timestamp, closest, apiKey
        );
        
        Request request = new Request.Builder().url(url).build();
        try (Response response = httpClient.newCall(request).execute()) {
            if (!response.isSuccessful()) {
                throw new IOException("Failed to get block by timestamp: " + response.code());
            }
            
            JsonObject json = gson.fromJson(response.body().string(), JsonObject.class);
            return json.get("result").getAsLong();
        }
    }
    
    private List<Transaction> fetchTransactions(String url, String walletAddress, boolean isTokenTransfer) 
            throws IOException, InterruptedException {
        // Rate limiting: Etherscan free tier is 5 calls/sec
        TimeUnit.MILLISECONDS.sleep(250);
        
        Request request = new Request.Builder().url(url).build();
        try (Response response = httpClient.newCall(request).execute()) {
            if (!response.isSuccessful()) {
                throw new IOException("Request failed: " + response.code());
            }
            
            String body = response.body().string();
            JsonObject json = gson.fromJson(body, JsonObject.class);
            
            if (!"1".equals(json.get("status").getAsString())) {
                String message = json.has("message") ? json.get("message").getAsString() : "Unknown error";
                if (message.contains("No transactions found")) {
                    return List.of();
                }
                log.warn("Etherscan returned error: {}", message);
                return List.of();
            }
            
            JsonArray results = json.getAsJsonArray("result");
            List<Transaction> transactions = new ArrayList<>();
            
            for (JsonElement elem : results) {
                JsonObject tx = elem.getAsJsonObject();
                transactions.add(parseTransaction(tx, walletAddress, isTokenTransfer));
            }
            
            return transactions;
        }
    }
    
    private Transaction parseTransaction(JsonObject tx, String walletAddress, boolean isTokenTransfer) {
        String from = tx.get("from").getAsString();
        String to = tx.has("to") && !tx.get("to").isJsonNull() ? tx.get("to").getAsString() : "";
        
        TransactionType type = from.equalsIgnoreCase(walletAddress) 
            ? TransactionType.OUT 
            : TransactionType.IN;
        
        BigDecimal value = null;
        BigDecimal tokenAmount = null;
        String contractAddress = null;
        String tokenSymbol = null;
        
        if (isTokenTransfer) {
            contractAddress = tx.get("contractAddress").getAsString();
            tokenSymbol = tx.has("tokenSymbol") ? tx.get("tokenSymbol").getAsString() : "???";
            int decimals = tx.has("tokenDecimal") ? tx.get("tokenDecimal").getAsInt() : 18;
            BigDecimal rawValue = new BigDecimal(tx.get("value").getAsString());
            tokenAmount = rawValue.divide(BigDecimal.TEN.pow(decimals), 6, RoundingMode.HALF_UP);
        } else {
            BigDecimal weiValue = new BigDecimal(tx.get("value").getAsString());
            value = weiValue.divide(WEI_TO_ETH, 6, RoundingMode.HALF_UP);
        }
        
        String methodName = null;
        if (tx.has("functionName") && !tx.get("functionName").isJsonNull()) {
            String fn = tx.get("functionName").getAsString();
            if (!fn.isEmpty()) {
                methodName = fn.contains("(") ? fn.substring(0, fn.indexOf("(")) : fn;
            }
        }
        
        return new Transaction(
            tx.get("hash").getAsString(),
            from,
            to,
            value,
            contractAddress,
            tokenSymbol,
            tokenAmount,
            methodName,
            Instant.ofEpochSecond(tx.get("timeStamp").getAsLong()),
            tx.get("blockNumber").getAsLong(),
            walletAddress,
            type
        );
    }
}
