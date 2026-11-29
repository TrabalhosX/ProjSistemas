from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
import json
import os
import sqlite3
from http_base import HttpClientBase, Payload

# banco sempre na raiz do projeto, nao importa de qual pasta o servico foi iniciado
DB = os.path.join(os.path.dirname(os.path.dirname(os.path.abspath(__file__))), "order_db.sqlite")

def abre_db():
    c = sqlite3.connect(DB)
    c.execute("CREATE TABLE IF NOT EXISTS pedidos (id TEXT PRIMARY KEY, status TEXT, total REAL)")
    c.commit()
    return c

class OrderItem:
    def __init__(self, a, b, c):
        self.product_id = a
        self.quantity = b
        self.unit_price = c

    def subtotal(self):
        return self.quantity * self.unit_price

class StockItem:
    def __init__(self, a, b):
        self.product_id = a
        self.available_quantity = b

    def reserve(self, q):
        if self.available_quantity >= q:
            self.available_quantity = self.available_quantity - q
            return True
        return False

class Stock:
    def __init__(self):
        self.items = [
            StockItem("p1", 10),
            StockItem("p2", 5)
        ]

    def reserve(self, lista):
        for x in lista:
            achou = False
            for y in self.items:
                if y.product_id == x.product_id:
                    achou = True
                    if not y.reserve(x.available_quantity):
                        return False
            if not achou:
                return False
        return True

class OrderAdapter(HttpClientBase):
    def __init__(self):
        super().__init__("http://localhost:5002", 5)

    def requestPayment(self, o, v):
        p = Payload("/pagar", {"order_id": o, "amount": v}, "POST")
        r = self.makeRequest(p, "http://localhost:5002")
        return self.send(r)

    def requestDelivery(self, o):
        p = Payload("/entregar", {"order_id": o}, "POST")
        r = self.makeRequest(p, "http://localhost:5003")
        return self.send(r)

class Order:
    def __init__(self, a, b):
        self.order_id = a
        self.items = b
        self.status = "PENDING"
        self.total = 0
        for k in b:
            self.total = self.total + k.subtotal()

    def salva(self):
        db = abre_db()
        db.execute("INSERT OR REPLACE INTO pedidos VALUES (?, ?, ?)", (self.order_id, self.status, self.total))
        db.commit()
        db.close()

    def authorize(self):
        coisa = []
        for i in self.items:
            coisa.append(StockItem(i.product_id, i.quantity))
        if est.reserve(coisa):
            self.status = "AUTHORIZED"
            self.salva()
            print("pedido autorizado:", self.order_id)
            if not adp.requestPayment(self.order_id, self.total):
                print("servico de pagamento nao respondeu, pedido", self.order_id, "continua AUTHORIZED")
        else:
            self.status = "CANCELLED"
            self.salva()
            print("sem estoque")

est = Stock()
adp = OrderAdapter()
bagulho = {}
erros = 0

class MeuServidor(BaseHTTPRequestHandler):
    def cors(self):
        self.send_header("Access-Control-Allow-Origin", "*")
        self.send_header("Access-Control-Allow-Methods", "GET, POST, OPTIONS")
        self.send_header("Access-Control-Allow-Headers", "Content-Type")

    def do_OPTIONS(self):
        self.send_response(200)
        self.cors()
        self.end_headers()

    def do_POST(self):
        global erros
        n = int(self.headers.get("Content-Length", 0))
        t = self.rfile.read(n).decode("utf-8")
        try:
            d = json.loads(t)
        except Exception:
            d = {}
        if self.path == "/criar":
            oi = str(d.get("order_id", "1"))
            it = [OrderItem("p1", 1, 50.0)]
            o = Order(oi, it)
            bagulho[oi] = o
            o.salva()
            o.authorize()
            self.send_response(200)
            self.cors()
            self.end_headers()
            self.wfile.write(json.dumps({"ok": True, "order_id": oi, "status": o.status}).encode("utf-8"))
        elif self.path == "/status_pagamento":
            oi = str(d.get("order_id", ""))
            st = d.get("status", "")
            print("pagamento voltou:", oi, st)
            if oi in bagulho:
                bagulho[oi].status = st
                bagulho[oi].salva()
                if st == "PAID":
                    if not adp.requestDelivery(oi):
                        print("servico de entrega nao respondeu, pedido", oi, "continua PAID")
            self.send_response(200)
            self.cors()
            self.end_headers()
            self.wfile.write(b"ok")
        elif self.path == "/status_entrega":
            oi = str(d.get("order_id", ""))
            st = d.get("status", "")
            print("entrega voltou:", oi, st)
            if oi in bagulho:
                bagulho[oi].status = st
                bagulho[oi].salva()
            self.send_response(200)
            self.cors()
            self.end_headers()
            self.wfile.write(b"ok")
        else:
            erros = erros + 1
            self.send_response(404)
            self.cors()
            self.end_headers()

    def do_GET(self):
        if self.path == "/metricas":
            m = {"service_name": "order", "latency_ms": 120, "error_rate": erros * 0.1}
            self.send_response(200)
            self.cors()
            self.end_headers()
            self.wfile.write(json.dumps(m).encode("utf-8"))
        elif self.path == "/pedidos":
            db = abre_db()
            linhas = db.execute("SELECT id, status, total FROM pedidos").fetchall()
            db.close()
            rr = []
            for x in linhas:
                rr.append({"id": x[0], "status": x[1], "total": x[2]})
            self.send_response(200)
            self.cors()
            self.end_headers()
            self.wfile.write(json.dumps(rr).encode("utf-8"))
        else:
            self.send_response(200)
            self.cors()
            self.end_headers()
            self.wfile.write(b"order rodando")

if __name__ == "__main__":
    abre_db().close()
    print("order service na porta 5001")
    s = ThreadingHTTPServer(("localhost", 5001), MeuServidor)
    s.serve_forever()
