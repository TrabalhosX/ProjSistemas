import com.sun.net.httpserver.HttpServer;
import com.sun.net.httpserver.HttpExchange;
import java.io.File;
import java.io.FileWriter;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.http.HttpRequest;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.concurrent.Executors;

class BancoPag {
    String arq = "payment_db.txt";

    public void salvar(String tx, String oi, double v, String st) {
        try {
            FileWriter fw = new FileWriter(arq, true);
            fw.write(tx + ";" + oi + ";" + v + ";" + st + "\n");
            fw.close();
        } catch (Exception e) {
            System.out.println("erro db: " + e.getMessage());
        }
    }

    public String lerTudo() {
        try {
            File f = new File(arq);
            if (!f.exists()) return "";
            return Files.readString(f.toPath(), StandardCharsets.UTF_8);
        } catch (Exception e) {
            return "";
        }
    }
}

interface PaymentMethod {
    boolean pay(double v);
}

class Cash implements PaymentMethod {
    private double change_for;

    public Cash(double c) {
        this.change_for = c;
    }

    public boolean pay(double v) {
        System.out.println("pagou no dinheiro troco pra " + change_for);
        return v <= change_for;
    }
}

class Pix implements PaymentMethod {
    private String transaction_id;

    public Pix(String t) {
        this.transaction_id = t;
    }

    public boolean pay(double v) {
        System.out.println("pagou no pix " + transaction_id + " valor " + v);
        return true;
    }
}

class Card implements PaymentMethod {
    private String last_four_digits;

    public Card(String n) {
        this.last_four_digits = n;
    }

    public boolean pay(double v) {
        System.out.println("pagou no cartao final " + last_four_digits);
        return true;
    }
}

class PaymentAdapter extends HttpClientBase {
    public PaymentAdapter() {
        super("http://localhost:5001", 5);
    }

    public boolean notifyOrder(String o, String s) {
        String j = this.mapper.praJson("order_id", o, "status", s);
        Payload p = new Payload("/status_pagamento", j);
        HttpRequest r = this.makeRequest(p);
        return this.send(r);
    }
}

class Payment {
    private String transaction_id;
    private String order_id;
    private PaymentMethod method;
    private String status;
    private PaymentAdapter adp;
    private BancoPag db;

    public Payment(String a, String b, PaymentMethod c, PaymentAdapter d, BancoPag e) {
        this.transaction_id = a;
        this.order_id = b;
        this.method = c;
        this.status = "PENDING";
        this.adp = d;
        this.db = e;
    }

    public boolean process(double v) {
        boolean x = this.method.pay(v);
        if (x) {
            this.status = "PAID";
        } else {
            this.status = "FAILED";
        }
        this.db.salvar(this.transaction_id, this.order_id, v, this.status);
        this.adp.notifyOrder(this.order_id, this.status);
        return x;
    }
}

public class PaymentService {
    static String pega(String s, String k) {
        int i = s.indexOf("\"" + k + "\"");
        if (i == -1) return "1";
        int p = s.indexOf(":", i) + 1;
        int f = s.indexOf(",", p);
        if (f == -1) f = s.indexOf("}", p);
        return s.substring(p, f).replace("\"", "").trim();
    }

    static void cors(HttpExchange ex) {
        ex.getResponseHeaders().add("Access-Control-Allow-Origin", "*");
        ex.getResponseHeaders().add("Access-Control-Allow-Methods", "GET, POST, OPTIONS");
        ex.getResponseHeaders().add("Access-Control-Allow-Headers", "Content-Type");
    }

    public static void main(String[] args) throws Exception {
        PaymentAdapter a = new PaymentAdapter();
        BancoPag b = new BancoPag();
        HttpServer srv = HttpServer.create(new InetSocketAddress(5002), 0);
        srv.setExecutor(Executors.newCachedThreadPool());

        srv.createContext("/pagar", (HttpExchange ex) -> {
            cors(ex);
            if (ex.getRequestMethod().equals("OPTIONS")) {
                ex.sendResponseHeaders(200, -1);
                return;
            }
            String t = new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            String oi = pega(t, "order_id");
            double v = 0;
            try {
                v = Double.parseDouble(pega(t, "amount"));
            } catch (Exception e) {
                v = 10.0;
            }
            Payment pg = new Payment("tx_" + oi, oi, new Pix("pix_" + oi), a, b);
            pg.process(v);
            byte[] r = "ok".getBytes(StandardCharsets.UTF_8);
            ex.sendResponseHeaders(200, r.length);
            OutputStream os = ex.getResponseBody();
            os.write(r);
            os.close();
        });

        srv.createContext("/pagamentos", (HttpExchange ex) -> {
            cors(ex);
            byte[] r = b.lerTudo().getBytes(StandardCharsets.UTF_8);
            ex.sendResponseHeaders(200, r.length);
            OutputStream os = ex.getResponseBody();
            os.write(r);
            os.close();
        });

        srv.createContext("/metricas", (HttpExchange ex) -> {
            cors(ex);
            String m = "{\"service_name\":\"payment\",\"latency_ms\":85,\"error_rate\":0.0}";
            byte[] r = m.getBytes(StandardCharsets.UTF_8);
            ex.sendResponseHeaders(200, r.length);
            OutputStream os = ex.getResponseBody();
            os.write(r);
            os.close();
        });

        System.out.println("payment service na porta 5002");
        srv.start();
    }
}

