from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
import json
import datetime
import os
import sqlite3
from http_base import HttpClientBase, Payload

# banco sempre na raiz do projeto, nao importa de qual pasta o servico foi iniciado
DB = os.path.join(os.path.dirname(os.path.dirname(os.path.abspath(__file__))), "notif_db.sqlite")

def abre_db():
    c = sqlite3.connect(DB)
    c.execute("CREATE TABLE IF NOT EXISTS logs (srv TEXT, lat INT, err REAL, alerta TEXT, hora TEXT)")
    c.commit()
    return c

class NotificationChannel:
    def send(self, m):
        return False

class Email(NotificationChannel):
    def __init__(self, e):
        self.email_address = e

    def send(self, m):
        print("EMAIL para", self.email_address, ":", m)
        return True

class SMS(NotificationChannel):
    def __init__(self, f):
        self.phone_number = f

    def send(self, m):
        print("SMS para", self.phone_number, ":", m)
        return True

class PushNotification(NotificationChannel):
    def __init__(self, tk):
        self.device_token = tk

    def send(self, m):
        print("PUSH para", self.device_token, ":", m)
        return True

class Notification:
    def __init__(self, a, b, c, d):
        self.notification_id = a
        self.recipient_id = b
        self.message = c
        self.channel = d
        self.status = "PENDING"

    def send(self):
        ok = self.channel.send(self.message)
        if ok:
            self.status = "SENT"
        else:
            self.status = "FAILED"
        return ok

class Alert:
    def __init__(self, a, b, c, d):
        self.alert_id = a
        self.service_name = b
        self.severity = c
        self.message = d

    def toNotification(self):
        ch = Email("admin@teste.com")
        return Notification("n_" + self.alert_id, "admin", self.message, ch)

class Metric:
    def __init__(self, a, b, c, d):
        self.service_name = a
        self.latency_ms = b
        self.error_rate = c
        self.timestamp = d

class NotificationAdapter(HttpClientBase):
    def __init__(self):
        super().__init__("http://localhost:5001", 5)

    def fetchMetrics(self, srv):
        portas = {
            "order": "http://localhost:5001",
            "payment": "http://localhost:5002",
            "delivery": "http://localhost:5003"
        }
        p = Payload("/metricas", None, "GET")
        r = self.makeRequest(p, portas.get(srv, "http://localhost:5001"))
        t = self.sendAndRead(r)
        if t is not None:
            x = self.mapper.pra_dict(t)
            return Metric(x.get("service_name", srv), x.get("latency_ms", 0), x.get("error_rate", 0.0), str(datetime.datetime.now()))
        return Metric(srv, 9999, 1.0, str(datetime.datetime.now()))

class Monitor:
    def __init__(self, a):
        self.metrics = []
        self.thresholds = {"latency_ms": 500, "error_rate": 0.5}
        self.adp = a

    def collect(self, srv):
        m = self.adp.fetchMetrics(srv)
        self.metrics.append(m)
        return m

    def evaluate(self, m):
        al = None
        if m.latency_ms > self.thresholds["latency_ms"] or m.error_rate > self.thresholds["error_rate"]:
            al = Alert("a1", m.service_name, "HIGH", "problema no " + m.service_name)
            nt = al.toNotification()
            nt.send()
        db = abre_db()
        db.execute("INSERT INTO logs VALUES (?, ?, ?, ?, ?)", (m.service_name, m.latency_ms, m.error_rate, "SIM" if al else "NAO", m.timestamp))
        db.commit()
        db.close()
        return al

z = NotificationAdapter()
mon = Monitor(z)

class TrecoHttp(BaseHTTPRequestHandler):
    def cors(self):
        self.send_header("Access-Control-Allow-Origin", "*")
        self.send_header("Access-Control-Allow-Methods", "GET, POST, OPTIONS")
        self.send_header("Access-Control-Allow-Headers", "Content-Type")

    def do_OPTIONS(self):
        self.send_response(200)
        self.cors()
        self.end_headers()

    def do_GET(self):
        if self.path == "/checar":
            lista = ["order", "payment", "delivery"]
            resp = []
            for k in lista:
                m = mon.collect(k)
                a = mon.evaluate(m)
                resp.append({"servico": k, "latencia": m.latency_ms, "alerta": a is not None})
            self.send_response(200)
            self.cors()
            self.end_headers()
            self.wfile.write(json.dumps(resp).encode("utf-8"))
        elif self.path == "/logs":
            db = abre_db()
            linhas = db.execute("SELECT srv, lat, err, alerta, hora FROM logs").fetchall()
            db.close()
            rr = []
            for x in linhas:
                rr.append({"srv": x[0], "lat": x[1], "err": x[2], "alerta": x[3], "hora": x[4]})
            self.send_response(200)
            self.cors()
            self.end_headers()
            self.wfile.write(json.dumps(rr).encode("utf-8"))
        else:
            self.send_response(200)
            self.cors()
            self.end_headers()
            self.wfile.write(b"monitor rodando")

if __name__ == "__main__":
    abre_db().close()
    print("notification service na porta 5004")
    s = ThreadingHTTPServer(("localhost", 5004), TrecoHttp)
    s.serve_forever()
