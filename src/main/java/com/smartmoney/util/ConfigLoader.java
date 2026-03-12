package com.smartmoney.util;

import com.smartmoney.model.Wallet;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

/**
 * Utility for loading configuration
 */
public class ConfigLoader {
    private static final Logger log = LoggerFactory.getLogger(ConfigLoader.class);
    
    private final Properties props;
    
    public ConfigLoader() throws IOException {
        this.props = new Properties();
        
        // Try to load from classpath first
        try (InputStream is = getClass().getClassLoader()
                .getResourceAsStream("application.properties")) {
            if (is != null) {
                props.load(is);
                log.info("Loaded config from classpath");
            }
        }
        
        // Override with external file if exists
        Path externalConfig = Path.of("application.properties");
        if (Files.exists(externalConfig)) {
            try (var reader = Files.newBufferedReader(externalConfig)) {
                props.load(reader);
                log.info("Loaded config from external file");
            }
        }
        
        // Override with environment variables
        loadFromEnv("ETHERSCAN_API_KEY", "etherscan.api.key");
        loadFromEnv("OPENAI_API_KEY", "openai.api.key");
        loadFromEnv("FEISHU_WEBHOOK_URL", "feishu.webhook.url");
    }
    
    private void loadFromEnv(String envName, String propName) {
        String value = System.getenv(envName);
        if (value != null && !value.isEmpty()) {
            props.setProperty(propName, value);
            log.debug("Loaded {} from environment", propName);
        }
    }
    
    public String get(String key) {
        return props.getProperty(key);
    }
    
    public String get(String key, String defaultValue) {
        return props.getProperty(key, defaultValue);
    }
    
    public String getRequired(String key) {
        String value = props.getProperty(key);
        if (value == null || value.isEmpty() || value.startsWith("YOUR_")) {
            throw new IllegalStateException("Missing required config: " + key);
        }
        return value;
    }
    
    /**
     * Load tracked wallets from config
     */
    public List<Wallet> getTrackedWallets() {
        String walletsStr = get("wallets.tracked", "");
        if (walletsStr.isEmpty()) {
            return List.of();
        }
        
        List<Wallet> wallets = new ArrayList<>();
        String[] addresses = walletsStr.split(",");
        
        for (String addr : addresses) {
            addr = addr.trim();
            if (!addr.isEmpty()) {
                // Check for label in format "address:label"
                if (addr.contains(":")) {
                    String[] parts = addr.split(":", 2);
                    wallets.add(new Wallet(parts[0].trim(), parts[1].trim()));
                } else {
                    wallets.add(new Wallet(addr));
                }
            }
        }
        
        return wallets;
    }
    
    /**
     * Load wallets from a JSON file
     */
    public List<Wallet> loadWalletsFromFile(Path path) throws IOException {
        // Simple line-based format: address,label,notes
        List<Wallet> wallets = new ArrayList<>();
        
        for (String line : Files.readAllLines(path)) {
            line = line.trim();
            if (line.isEmpty() || line.startsWith("#")) continue;
            
            String[] parts = line.split(",", 3);
            String address = parts[0].trim();
            String label = parts.length > 1 ? parts[1].trim() : null;
            String notes = parts.length > 2 ? parts[2].trim() : null;
            
            if (label == null || label.isEmpty()) {
                wallets.add(new Wallet(address));
            } else {
                wallets.add(new Wallet(address, label, notes));
            }
        }
        
        return wallets;
    }
}
