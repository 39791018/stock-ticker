#!/usr/bin/env python3
"""股票跑马灯 - 行情数据服务 + H5前端"""

import json, os, time, re, threading
from urllib.request import Request, urlopen
from http.server import HTTPServer, BaseHTTPRequestHandler
from urllib.parse import urlparse

STOCKS_FILE = os.path.join(os.path.dirname(__file__), 'stocks.json')
PORT = 8899
UPDATE_INTERVAL = 5  # 每5秒更新一次行情

cache = {"quotes": [], "updated_at": 0, "lock": threading.Lock()}

def load_stocks():
    with open(STOCKS_FILE) as f:
        return json.load(f)["stocks"]

def parse_a_share(data: str, code: str) -> dict:
    """解析A股数据"""
    parts = data.split(',')
    return {
        "code": code,
        "name": parts[0],
        "price": float(parts[3]) if parts[3] else 0,
        "change": float(parts[3]) - float(parts[2]) if parts[2] and parts[3] else 0,
        "change_pct": round((float(parts[3]) - float(parts[2])) / float(parts[2]) * 100, 2) if parts[2] and float(parts[2]) > 0 else 0,
        "open": float(parts[1]) if parts[1] else 0,
        "high": float(parts[4]) if parts[4] else 0,
        "low": float(parts[5]) if parts[5] else 0,
        "volume": parts[8] if len(parts) > 8 else "0",
        "amount": parts[9] if len(parts) > 9 else "0",
        "time": parts[31] if len(parts) > 31 else "",
        "market": "A股"
    }

def parse_hk(data: str, code: str) -> dict:
    """解析港股数据"""
    parts = data.split(',')
    name = parts[1] if len(parts) > 1 else code
    price = float(parts[6]) if len(parts) > 6 and parts[6] else 0
    pre_close = float(parts[5]) if len(parts) > 5 and parts[5] else 0
    change = price - pre_close if pre_close > 0 else 0
    change_pct = round(change / pre_close * 100, 2) if pre_close > 0 else 0
    return {
        "code": code,
        "name": name,
        "price": price,
        "change": round(change, 3),
        "change_pct": change_pct,
        "open": float(parts[2]) if len(parts) > 2 and parts[2] else 0,
        "high": float(parts[3]) if len(parts) > 3 and parts[3] else 0,
        "low": float(parts[4]) if len(parts) > 4 and parts[4] else 0,
        "volume": parts[11] if len(parts) > 11 else "0",
        "amount": parts[10] if len(parts) > 10 else "0",
        "time": parts[14] if len(parts) > 14 else "",
        "market": "港股"
    }

def parse_us(data: str, code: str) -> dict:
    """解析美股数据"""
    parts = data.split(',')
    name = parts[0] if parts[0] else code
    price = float(parts[1]) if len(parts) > 1 and parts[1] else 0
    change_pct = float(parts[2]) if len(parts) > 2 and parts[2] else 0
    change = float(parts[4]) if len(parts) > 4 and parts[4] else 0
    return {
        "code": code,
        "name": name,
        "price": price,
        "change": round(change, 3),
        "change_pct": change_pct,
        "open": float(parts[5]) if len(parts) > 5 and parts[5] else 0,
        "high": float(parts[6]) if len(parts) > 6 and parts[6] else 0,
        "low": float(parts[7]) if len(parts) > 7 and parts[7] else 0,
        "volume": parts[12] if len(parts) > 12 else "0",
        "amount": parts[32] if len(parts) > 32 else "0",
        "time": parts[3] if len(parts) > 3 else "",
        "market": "美股"
    }

def fetch_quotes():
    """拉取所有股票行情"""
    stocks = load_stocks()
    a_shares = [s["code"] for s in stocks if s["code"].startswith("sh") or s["code"].startswith("sz")]
    hk_stocks = [s["code"] for s in stocks if s["code"].startswith("hk")]
    us_stocks = [s["code"] for s in stocks if s["code"].startswith("gb")]
    
    results = []
    
    # A股
    if a_shares:
        try:
            codes = ",".join(a_shares)
            req = Request(f"https://hq.sinajs.cn/list={codes}", headers={"Referer": "https://finance.sina.com.cn"})
            resp = urlopen(req, timeout=10).read()
            raw = resp.decode("GBK")
            for line in raw.strip().split("\n"):
                if "=" in line:
                    code = line.split("=")[0].split("_")[-1]
                    data = line.split("\"")[1]
                    results.append(parse_a_share(data, code))
        except Exception as e:
            print(f"A股接口错误: {e}")
    
    # 港股
    if hk_stocks:
        try:
            codes = ",".join(hk_stocks)
            req = Request(f"https://hq.sinajs.cn/list={codes}", headers={"Referer": "https://finance.sina.com.cn"})
            resp = urlopen(req, timeout=10).read()
            raw = resp.decode("GBK")
            for line in raw.strip().split("\n"):
                if "=" in line:
                    code = line.split("=")[0].split("_")[-1]
                    data = line.split("\"")[1]
                    results.append(parse_hk(data, code))
        except Exception as e:
            print(f"港股接口错误: {e}")
    
    # 美股
    if us_stocks:
        try:
            codes = ",".join(us_stocks)
            req = Request(f"https://hq.sinajs.cn/list={codes}", headers={"Referer": "https://finance.sina.com.cn"})
            resp = urlopen(req, timeout=10).read().decode("GBK")
            for line in resp.strip().split("\n"):
                if "=" in line:
                    code = line.split("=")[0].split("_")[-1]
                    data = line.split("\"")[1]
                    results.append(parse_us(data, code))
        except Exception as e:
            print(f"美股接口错误: {e}")
    
    return results

def update_loop():
    """定时更新缓存的后台线程"""
    while True:
        try:
            quotes = fetch_quotes()
            with cache["lock"]:
                cache["quotes"] = quotes
                cache["updated_at"] = time.time()
            print(f"[{time.strftime('%H:%M:%S')}] 行情更新: {len(quotes)}支股票")
        except Exception as e:
            print(f"更新失败: {e}")
        time.sleep(UPDATE_INTERVAL)

class Handler(BaseHTTPRequestHandler):
    def do_GET(self):
        parsed = urlparse(self.path)
        path = parsed.path
        
        if path == "/api/quotes":
            self.send_response(200)
            self.send_header("Content-Type", "application/json; charset=utf-8")
            self.send_header("Access-Control-Allow-Origin", "*")
            self.end_headers()
            with cache["lock"]:
                data = json.dumps({"quotes": cache["quotes"], "updated_at": cache["updated_at"]}, ensure_ascii=False)
            self.wfile.write(data.encode())
        
        elif path == "/api/stocks":
            self.send_response(200)
            self.send_header("Content-Type", "application/json; charset=utf-8")
            self.send_header("Access-Control-Allow-Origin", "*")
            self.end_headers()
            with open(STOCKS_FILE) as f:
                self.wfile.write(f.read().encode())
        
        elif path == "/" or path == "/index.html":
            self.send_response(200)
            self.send_header("Content-Type", "text/html; charset=utf-8")
            self.end_headers()
            html_path = os.path.join(os.path.dirname(__file__), "static", "index.html")
            with open(html_path) as f:
                self.wfile.write(f.read().encode())
        
        else:
            self.send_response(404)
            self.end_headers()
            self.wfile.write(b"404")
    
    def log_message(self, format, *args):
        pass  # 减少日志输出

def main():
    # 先拉一次数据
    print("正在初始化行情数据...")
    quotes = fetch_quotes()
    with cache["lock"]:
        cache["quotes"] = quotes
        cache["updated_at"] = time.time()
    print(f"初始化完成: {len(quotes)}支股票")
    
    # 启动定时更新线程
    t = threading.Thread(target=update_loop, daemon=True)
    t.start()
    
    # 启动HTTP服务
    server = HTTPServer(("0.0.0.0", PORT), Handler)
    print(f"股票跑马灯服务已启动: http://localhost:{PORT}")
    print(f"内网访问: http://<服务器IP>:{PORT}")
    print(f"按 Ctrl+C 停止")
    try:
        server.serve_forever()
    except KeyboardInterrupt:
        print("\n服务已停止")

if __name__ == "__main__":
    main()
