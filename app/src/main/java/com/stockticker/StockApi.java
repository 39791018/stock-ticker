package com.stockticker;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.text.DecimalFormat;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 股票行情数据 */
public class StockApi {

    public static class Stock {
        public String code = "";
        public String name = "";
        public String market = "";
        public double price;
        public double change;
        public double changePct;
        public double open;
        public double high;
        public double low;
        public double preClose;
        public String volume = "0";
        public String amount = "0";
        public String time = "";

        public String priceStr() {
            return String.format("%.2f", price);
        }
        public String changeStr() {
            return String.format("%+.2f", change);
        }
        public String changePctStr() {
            return String.format("%+.2f%%", changePct);
        }
        public boolean isUp() { return change >= 0; }
        public String volStr() {
            try {
                double v = Double.parseDouble(volume);
                if (v >= 100000000) return String.format("%.2f亿", v / 100000000);
                if (v >= 10000) return String.format("%.2f万", v / 10000);
                return String.format("%.0f", v);
            } catch (Exception e) { return "--"; }
        }
    }

    // 自选股列表 code -> name
    public static final Map<String, String[]> DEFAULT_STOCKS = new LinkedHashMap<>();
    static {
        DEFAULT_STOCKS.put("sh600519", new String[]{"贵州茅台", "A股"});
        DEFAULT_STOCKS.put("sh600036", new String[]{"招商银行", "A股"});
        DEFAULT_STOCKS.put("sz000858", new String[]{"五粮液", "A股"});
        DEFAULT_STOCKS.put("sh601012", new String[]{"隆基绿能", "A股"});
        DEFAULT_STOCKS.put("hk00700", new String[]{"腾讯控股", "港股"});
        DEFAULT_STOCKS.put("hk01810", new String[]{"小米集团", "港股"});
        DEFAULT_STOCKS.put("hk09988", new String[]{"阿里巴巴", "港股"});
        DEFAULT_STOCKS.put("gb_aapl", new String[]{"苹果", "美股"});
        DEFAULT_STOCKS.put("gb_tsla", new String[]{"特斯拉", "美股"});
        DEFAULT_STOCKS.put("gb_msft", new String[]{"微软", "美股"});
    }

    /** 从新浪接口拉取行情 */
    public static List<Stock> fetchQuotes() throws Exception {
        List<Stock> result = new ArrayList<>();

        // 按市场分组请求
        String[] markets = {"A股", "港股", "美股"};
        for (String market : markets) {
            StringBuilder sb = new StringBuilder();
            Map<String, Integer> codeIndices = new LinkedHashMap<>();
            int i = 0;
            for (Map.Entry<String, String[]> entry : DEFAULT_STOCKS.entrySet()) {
                String code = entry.getKey();
                String mkt = entry.getValue()[1];
                if (mkt.equals(market)) {
                    if (sb.length() > 0) sb.append(",");
                    sb.append(code);
                    codeIndices.put(code, i);
                }
                i++;
            }
            if (sb.length() > 0) {
                result.addAll(fetchMarket(sb.toString(), codeIndices, market));
            }
        }

        return result;
    }

    private static List<Stock> fetchMarket(String codes, Map<String, Integer> indices, String market) throws Exception {
        URL url = new URL("https://hq.sinajs.cn/list=" + codes);
        HttpURLConnection conn = (HttpURLConnection) url.openConnection();
        conn.setRequestProperty("Referer", "https://finance.sina.com.cn");
        conn.setRequestProperty("User-Agent", "Mozilla/5.0");
        conn.setRequestProperty("Accept-Charset", "GBK");
        conn.setConnectTimeout(10000);
        conn.setReadTimeout(10000);

        BufferedReader reader = new BufferedReader(
                new InputStreamReader(conn.getInputStream(), "GBK"));
        List<Stock> stocks = new ArrayList<>();
        String line;
        while ((line = reader.readLine()) != null) {
            line = line.trim();
            if (!line.contains("=")) continue;
            try {
                String[] parts = line.split("=");
                String varName = parts[0];
                String data = parts[1].replaceAll("[\";]", "");
                String code = varName.substring(varName.lastIndexOf("_") + 1);
                Stock s = parseStock(data, code, market);
                if (s != null) stocks.add(s);
            } catch (Exception ignored) {}
        }
        reader.close();
        return stocks;
    }

    private static Stock parseStock(String data, String code, String market) {
        Stock s = new Stock();
        s.code = code;
        s.market = market;

        // 查名字
        String[] info = DEFAULT_STOCKS.get(code);
        if (info != null) s.name = info[0];

        String[] p = data.split(",");
        try {
            if (market.equals("A股") && p.length > 9) {
                if (s.name.isEmpty()) s.name = p[0];
                s.open = parseDouble(p[1]);
                s.preClose = parseDouble(p[2]);
                s.price = parseDouble(p[3]);
                s.high = parseDouble(p[4]);
                s.low = parseDouble(p[5]);
                s.volume = p[8];
                s.amount = p[9];
                s.time = p.length > 31 ? p[31] : "";
            } else if (market.equals("港股") && p.length > 8) {
                if (s.name.isEmpty()) s.name = p.length > 1 ? p[1] : code;
                s.open = parseDouble(p[2]);
                s.high = parseDouble(p[3]);
                s.low = parseDouble(p[4]);
                s.preClose = parseDouble(p[5]);
                s.price = parseDouble(p[6]);
                s.volume = p.length > 11 ? p[11] : "0";
                s.amount = p.length > 10 ? p[10] : "0";
                s.time = p.length > 14 ? p[14] : "";
            } else if (market.equals("美股") && p.length > 8) {
                if (s.name.isEmpty() && p.length > 0) s.name = p[0];
                s.price = parseDouble(p[1]);
                s.high = parseDouble(p[6]);
                s.low = parseDouble(p[7]);
                s.open = parseDouble(p[5]);
                s.volume = p.length > 12 ? p[12] : "0";
                s.amount = p.length > 32 ? p[32] : "0";
                s.time = p.length > 3 ? p[3] : "";
                // 美股change_pct就在第3个字段
                s.changePct = parseDouble(p[2]);
                s.change = parseDouble(p[4]);
                s.preClose = s.price - s.change;
            }

            // 计算涨跌
            if (s.preClose > 0 && !market.equals("美股")) {
                s.change = s.price - s.preClose;
                s.changePct = s.change / s.preClose * 100;
            }
        } catch (Exception e) {
            return null;
        }
        return s;
    }

    private static double parseDouble(String s) {
        try { return Double.parseDouble(s.trim()); } catch (Exception e) { return 0; }
    }
}
