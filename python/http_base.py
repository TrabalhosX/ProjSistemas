import urllib.request
import json

class DataMapper:
    def pra_texto(self, c):
        return json.dumps(c)

    def pra_dict(self, t):
        return json.loads(t)

class Payload:
    def __init__(self, r, d=None, m="POST"):
        self.r = r
        self.d = d
        self.m = m

class HttpClientBase:
    def __init__(self, u, t=5):
        self.http_client = urllib.request
        self.base_url = u
        self.timeout = t
        self.mapper = DataMapper()

    # u permite mandar para outro servico sem alterar self.base_url,
    # que e compartilhado entre as threads do servidor
    def makeRequest(self, p, u=None):
        l = (u or self.base_url) + p.r
        if p.m == "GET":
            return urllib.request.Request(l, method="GET")
        b = self.mapper.pra_texto(p.d).encode("utf-8")
        return urllib.request.Request(l, data=b, headers={"Content-Type": "application/json"}, method="POST")

    # devolve o corpo da resposta, ou None se a chamada falhou
    def sendAndRead(self, req):
        try:
            with self.http_client.urlopen(req, timeout=self.timeout) as a:
                if a.status != 200:
                    return None
                return a.read().decode("utf-8")
        except Exception as e:
            print("deu ruim no http:", req.full_url, e)
            return None

    def send(self, req):
        return self.sendAndRead(req) is not None
