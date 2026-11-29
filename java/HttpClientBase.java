import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;

class DataMapper {
    public String praJson(String k1, String v1, String k2, String v2) {
        return "{\"" + k1 + "\":\"" + v1 + "\",\"" + k2 + "\":\"" + v2 + "\"}";
    }
}

class Payload {
    public String r;
    public String d;

    public Payload(String r, String d) {
        this.r = r;
        this.d = d;
    }
}

public abstract class HttpClientBase {
    protected HttpClient http_client;
    protected String base_url;
    protected int timeout;
    protected DataMapper mapper;

    public HttpClientBase(String u, int t) {
        this.base_url = u;
        this.timeout = t;
        this.http_client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(t)).build();
        this.mapper = new DataMapper();
    }

    protected HttpRequest makeRequest(Payload p) {
        return HttpRequest.newBuilder()
                .uri(URI.create(this.base_url + p.r))
                .timeout(Duration.ofSeconds(this.timeout))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(p.d))
                .build();
    }

    public boolean send(HttpRequest req) {
        try {
            HttpResponse<String> a = this.http_client.send(req, HttpResponse.BodyHandlers.ofString());
            return a.statusCode() == 200;
        } catch (Exception e) {
            System.out.println("erro http: " + e.getMessage());
            return false;
        }
    }
}
