import com.sun.net.httpserver.*;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

class bank_system {

    private String user_name;
    private double balance;
    private String email;
    private String password;

    public bank_system(String name, double deposit, String input_email, String input_pass) {
        this.user_name = name;
        if (deposit > 0) {
            this.balance = deposit;
        }
        this.email = input_email;
        this.password = input_pass;
    }

    public String get_name() {
        return user_name;
    }

    public double get_balance() {
        return balance;
    }

    public String get_email() {
        return email;
    }

    public boolean validate_pass(String input_email, String input) {
        return email.equals(input_email) && password.equals(input);
    }

    public boolean deposit(double inputDeposit) {
        if (inputDeposit > 0) {
            this.balance += inputDeposit;
            System.out.println("Successfully deposited: " + inputDeposit);
            return true;
        }
        System.out.println("invalid amount!");
        return false;
    }

    public boolean widraw(double inputWidraw) {
        if (inputWidraw > 0 && inputWidraw <= this.balance) {
            this.balance -= inputWidraw;
            System.out.println("success widraw: " + inputWidraw);
            return true;
        }
        System.out.println("invalid widraw or insuficient balance!");
        return false;
    }

    public boolean transfer(bank_system receiver, double amount) {
        if (receiver == null || receiver == this) {
            System.out.println("invalid receiver!");
            return false;
        }
        if (amount > 0 && amount <= this.balance) {
            this.balance -= amount;
            receiver.balance += amount;
            System.out.println("Successfully transferred " + amount + " to " + receiver.get_name());
            return true;
        }
        System.out.println("invalid amount or insufficient balance!");
        return false;
    }
}

public class Main {

    static Map<String, bank_system> accounts = new HashMap<>(); // email -> account
    static Map<String, bank_system> sessions = new HashMap<>(); // token -> logged in account

    public static void main(String[] args) throws Exception {
        if (!Files.isDirectory(Paths.get("public"))) {
            System.out.println("Folder 'public' not found in: " + Paths.get("").toAbsolutePath());
            System.out.println("Run this program from the folder that contains Main.java and public/");
            return;
        }
        HttpServer server = HttpServer.create(new InetSocketAddress(8080), 0);
        server.createContext("/", Main::handle);
        server.start();
        System.out.println("Bank server running. Open http://localhost:8080");
    }

    // ---------- requests ----------
    static void handle(HttpExchange ex) throws IOException {
        String path = ex.getRequestURI().getPath();
        try {
            if (ex.getRequestMethod().equals("POST")) {
                String body = new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
                sendHtml(ex, route(path, parse(body)));
            } else if (path.equals("/style.css")) {
                byte[] css = Files.readAllBytes(Paths.get("public", "style.css"));
                send(ex, 200, "text/css; charset=utf-8", css);
            } else {
                sendHtml(ex, authPage("", true));
            }
        } catch (Exception e) {
            e.printStackTrace();
            send(ex, 500, "text/plain", "Server error".getBytes(StandardCharsets.UTF_8));
        }
    }

    static String route(String path, Map<String, String> p) throws IOException {
        String email = p.getOrDefault("email", "").trim().toLowerCase();

        if (path.equals("/create")) {
            String name = p.getOrDefault("name", "").trim();
            String pass = p.getOrDefault("password", "");
            if (name.isEmpty() || email.isEmpty() || pass.isEmpty()) {
                return authPage("Fill in every field.", false);
            }
            if (accounts.containsKey(email)) {
                return authPage("Email already exist!", false);
            }
            accounts.put(email, new bank_system(name, num(p.get("deposit")), email, pass));
            return authPage("Account created. Log in below.", true);
        }

        if (path.equals("/login")) {
            bank_system acc = accounts.get(email);
            if (acc != null && acc.validate_pass(email, p.getOrDefault("password", ""))) {
                String token = UUID.randomUUID().toString();
                sessions.put(token, acc);
                return dashPage(acc, token, "", true);
            }
            return authPage("Wrong email or password.", false);
        }

        // everything below needs a logged in user
        String token = p.getOrDefault("token", "");
        bank_system bank = sessions.get(token);
        if (bank == null) {
            return authPage("Session expired. Please log in again.", false);
        }
        double amount = num(p.get("amount"));

        switch (path) {
            case "/deposit":
                if (bank.deposit(amount)) return dashPage(bank, token, "Deposited " + money(amount) + ".", true);
                return dashPage(bank, token, "Enter an amount greater than 0.", false);

            case "/withdraw":
                if (bank.widraw(amount)) return dashPage(bank, token, "Withdrew " + money(amount) + ".", true);
                return dashPage(bank, token, "Invalid amount or not enough balance.", false);

            case "/transfer": {
                bank_system receiver = accounts.get(email);
                if (receiver == null) return dashPage(bank, token, "No account with that email.", false);
                if (receiver == bank) return dashPage(bank, token, "You can't send money to yourself.", false);
                if (bank.transfer(receiver, amount)) {
                    return dashPage(bank, token, "Sent " + money(amount) + " to " + receiver.get_name() + ".", true);
                }
                return dashPage(bank, token, "Invalid amount or not enough balance.", false);
            }

            case "/logout":
                sessions.remove(token);
                return authPage("Logged out.", true);

            default:
                return dashPage(bank, token, "Unknown action.", false);
        }
    }

    // ---------- pages (filled into the HTML files in public/) ----------
    static String authPage(String msg, boolean ok) throws IOException {
        return render("index.html", vars("message", msg, "cls", ok ? "ok" : "err"));
    }

    static String dashPage(bank_system b, String token, String msg, boolean ok) throws IOException {
        return render("dashboard.html", vars(
            "name", b.get_name(),
            "email", b.get_email(),
            "balance", money(b.get_balance()),
            "token", token,
            "message", msg,
            "cls", ok ? "ok" : "err"));
    }

    static String render(String file, Map<String, String> v) throws IOException {
        String html = new String(Files.readAllBytes(Paths.get("public", file)), StandardCharsets.UTF_8);
        for (Map.Entry<String, String> e : v.entrySet()) {
            html = html.replace("{{" + e.getKey() + "}}", h(e.getValue()));
        }
        return html;
    }

    // ---------- helpers ----------
    static Map<String, String> vars(String... kv) {
        Map<String, String> m = new HashMap<>();
        for (int i = 0; i + 1 < kv.length; i += 2) m.put(kv[i], kv[i + 1]);
        return m;
    }

    static void sendHtml(HttpExchange ex, String html) throws IOException {
        send(ex, 200, "text/html; charset=utf-8", html.getBytes(StandardCharsets.UTF_8));
    }

    static void send(HttpExchange ex, int code, String type, byte[] data) throws IOException {
        ex.getResponseHeaders().set("Content-Type", type);
        ex.sendResponseHeaders(code, data.length);
        try (OutputStream os = ex.getResponseBody()) {
            os.write(data);
        }
    }

    static Map<String, String> parse(String body) throws UnsupportedEncodingException {
        Map<String, String> map = new HashMap<>();
        if (body.isEmpty()) return map;
        for (String pair : body.split("&")) {
            String[] kv = pair.split("=", 2);
            String k = URLDecoder.decode(kv[0], "UTF-8");
            String v = kv.length > 1 ? URLDecoder.decode(kv[1], "UTF-8") : "";
            map.put(k, v);
        }
        return map;
    }

    static double num(String s) {
        try {
            double v = Double.parseDouble(s);
            return (Double.isNaN(v) || Double.isInfinite(v)) ? 0 : v;
        } catch (Exception e) {
            return 0;
        }
    }

    static String money(double v) {
        return String.format(Locale.US, "%.2f", v);
    }

    static String h(String s) {
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
    }
}
