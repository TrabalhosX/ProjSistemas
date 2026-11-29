import com.sun.net.httpserver.HttpServer;
import com.sun.net.httpserver.HttpExchange;
import java.io.File;
import java.io.FileWriter;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.http.HttpRequest;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.*;
import java.util.concurrent.Executors;

class BancoEnt {
    String arq = "delivery_db.txt";

    public void salvar(String oi, String mot, String placa, String st) {
        try {
            FileWriter fw = new FileWriter(arq, true);
            fw.write(oi + ";" + mot + ";" + placa + ";" + st + "\n");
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

enum VehicleType {
    TRUCK, CAR, MOTORCYCLE
}

class Address {
    String street;
    int street_number;
    String complement;
    String district;
    String city;
    String state;
    String postal_code;
    String country;

    public Address(String a, int b, String c, String d, String e, String f, String g, String h) {
        this.street = a;
        this.street_number = b;
        this.complement = c;
        this.district = d;
        this.city = e;
        this.state = f;
        this.postal_code = g;
        this.country = h;
    }
}

class Node {
    String node_id;
    Address address;

    public Node(String a, Address b) {
        this.node_id = a;
        this.address = b;
    }
}

class Edge {
    String edge_id;
    String source_node_id;
    String target_node_id;

    public Edge(String a, String b, String c) {
        this.edge_id = a;
        this.source_node_id = b;
        this.target_node_id = c;
    }
}

class Vehicle {
    String license_plate;
    VehicleType type;
    double capacity_kg;
    double price_per_km;

    public Vehicle(String a, VehicleType b, double c, double d) {
        this.license_plate = a;
        this.type = b;
        this.capacity_kg = c;
        this.price_per_km = d;
    }
}

class RoutePlan {
    String route_plan_id;
    List<Node> nodes;
    List<Edge> edges;
    double distance_km;

    public RoutePlan(String a, List<Node> b, List<Edge> c, double d) {
        this.route_plan_id = a;
        this.nodes = b;
        this.edges = c;
        this.distance_km = d;
    }
}

class Route {
    List<RoutePlan> route_plan_history = new ArrayList<>();

    public RoutePlan calculateRoute(List<Address> stops) {
        List<Node> ns = new ArrayList<>();
        List<Edge> es = new ArrayList<>();
        int k = 0;
        for (Address x : stops) {
            ns.add(new Node("n" + k, x));
            if (k > 0) {
                es.add(new Edge("e" + k, "n" + (k - 1), "n" + k));
            }
            k++;
        }
        RoutePlan rp = new RoutePlan("rp_" + route_plan_history.size(), ns, es, stops.size() * 2.5);
        route_plan_history.add(rp);
        return rp;
    }
}

class Driver {
    String name;
    String cpf;
    Date birth_date;

    public Driver(String a, String b, Date c) {
        this.name = a;
        this.cpf = b;
        this.birth_date = c;
    }
}

class DeliveryAdapter extends HttpClientBase {
    public DeliveryAdapter() {
        super("http://localhost:5001", 5);
    }

    public boolean notifyOrder(String o, String s) {
        String j = this.mapper.praJson("order_id", o, "status", s);
        Payload p = new Payload("/status_entrega", j);
        HttpRequest r = this.makeRequest(p);
        return this.send(r);
    }
}

class Delivery {
    String order_id;
    String status;
    HashMap<Driver, Vehicle> vehicles_and_drivers = new HashMap<>();
    HashMap<Route, Driver> active_routes = new HashMap<>();
    DeliveryAdapter adp;
    BancoEnt db;

    public Delivery(String o, DeliveryAdapter a, BancoEnt b) {
        this.order_id = o;
        this.status = "PENDING";
        this.adp = a;
        this.db = b;
    }

    public boolean setDriver(Driver d, Vehicle v) {
        vehicles_and_drivers.put(d, v);
        return true;
    }

    public boolean setRoute(Driver d, RoutePlan rp) {
        Route rt = new Route();
        rt.route_plan_history.add(rp);
        active_routes.put(rt, d);
        this.status = "DELIVERED";
        Vehicle v = vehicles_and_drivers.get(d);
        String pl = v != null ? v.license_plate : "SEM";
        this.db.salvar(order_id, d.name, pl, this.status);
        System.out.println("entregou pedido " + order_id + " com " + d.name);
        adp.notifyOrder(order_id, this.status);
        return true;
    }
}

public class DeliveryService {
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
        DeliveryAdapter a = new DeliveryAdapter();
        BancoEnt b = new BancoEnt();
        HttpServer srv = HttpServer.create(new InetSocketAddress(5003), 0);
        srv.setExecutor(Executors.newCachedThreadPool());

        srv.createContext("/entregar", (HttpExchange ex) -> {
            cors(ex);
            if (ex.getRequestMethod().equals("OPTIONS")) {
                ex.sendResponseHeaders(200, -1);
                return;
            }
            String t = new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            String oi = pega(t, "order_id");
            Delivery del = new Delivery(oi, a, b);
            Driver z = new Driver("Joao", "12345678900", new Date());
            Vehicle v = new Vehicle("ABC1234", VehicleType.MOTORCYCLE, 20.0, 2.5);
            del.setDriver(z, v);
            List<Address> l = new ArrayList<>();
            l.add(new Address("Rua A", 10, "", "Centro", "Fortaleza", "CE", "60000", "BR"));
            l.add(new Address("Rua B", 20, "", "Aldeota", "Fortaleza", "CE", "60100", "BR"));
            Route rt = new Route();
            RoutePlan rp = rt.calculateRoute(l);
            del.setRoute(z, rp);
            byte[] r = "ok".getBytes(StandardCharsets.UTF_8);
            ex.sendResponseHeaders(200, r.length);
            OutputStream os = ex.getResponseBody();
            os.write(r);
            os.close();
        });

        srv.createContext("/entregas", (HttpExchange ex) -> {
            cors(ex);
            byte[] r = b.lerTudo().getBytes(StandardCharsets.UTF_8);
            ex.sendResponseHeaders(200, r.length);
            OutputStream os = ex.getResponseBody();
            os.write(r);
            os.close();
        });

        srv.createContext("/metricas", (HttpExchange ex) -> {
            cors(ex);
            String m = "{\"service_name\":\"delivery\",\"latency_ms\":95,\"error_rate\":0.0}";
            byte[] r = m.getBytes(StandardCharsets.UTF_8);
            ex.sendResponseHeaders(200, r.length);
            OutputStream os = ex.getResponseBody();
            os.write(r);
            os.close();
        });

        System.out.println("delivery service na porta 5003");
        srv.start();
    }
}
