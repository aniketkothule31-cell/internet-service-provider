package com.isp.web;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Web front-end for the ISP management system (pure core Java: com.sun.net.httpserver, no frameworks).
 * It exists so the application can be driven by Selenium; it uses the same MySQL database as the Swing app.
 */
public class App {
    private final Dao dao = new Dao();
    private final Set<String> sessions = ConcurrentHashMap.newKeySet();
    private HttpServer server;

    public static void main(String[] args) throws Exception {
        Db.initSchema();
        App app = new App();
        int port = Integer.getInteger("isp.port", 8080);
        app.start(port);
        System.out.println("ISP web app running at http://localhost:" + port + "  (login: admin / admin)");
    }

    public void start(int port) throws IOException {
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), port), 0);
        server.createContext("/", this::handle);
        server.start();
    }

    public void stop() {
        if (server != null) server.stop(0);
    }

    // ------------------------------------------------------------------ routing
    private void handle(HttpExchange ex) throws IOException {
        try {
            String path = ex.getRequestURI().getPath();
            boolean post = "POST".equals(ex.getRequestMethod());
            Map<String, String> q = parse(ex.getRequestURI().getRawQuery());
            Map<String, String> f = post
                    ? parse(new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8)) : Map.of();

            if (path.equals("/login")) {
                if (post) doLogin(ex, f); else send(ex, 200, loginPage(q.get("err")));
                return;
            }
            if (path.equals("/logout")) {
                String sid = sessionId(ex);
                if (sid != null) sessions.remove(sid);
                ex.getResponseHeaders().add("Set-Cookie", "SID=; Path=/; Max-Age=0");
                redirect(ex, "/login?err=" + enc("You have been logged out."));
                return;
            }
            if (!isAuthed(ex)) { redirect(ex, "/login"); return; }

            switch (path) {
                case "/", "/dashboard" -> send(ex, 200, dashboard());
                case "/customers" -> { if (post) addCustomer(ex, f); else send(ex, 200, customersPage(q)); }
                case "/plans" -> { if (post) addPlan(ex, f); else send(ex, 200, plansPage(q)); }
                case "/plans/delete" -> { if (post) deletePlan(ex, f); else notFound(ex); }
                case "/complaints" -> { if (post) addComplaint(ex, f); else send(ex, 200, complaintsPage(q)); }
                case "/complaints/solve" -> { if (post) solveComplaint(ex, f); else notFound(ex); }
                case "/employees" -> { if (post) addEmployee(ex, f); else send(ex, 200, employeesPage(q)); }
                case "/employees/leave" -> { if (post) setLeave(ex, f); else notFound(ex); }
                case "/payments" -> { if (post) addPayment(ex, f); else send(ex, 200, paymentsPage(q)); }
                default -> notFound(ex);
            }
        } catch (SQLException e) {
            e.printStackTrace();
            send(ex, 500, layout("Error", "<h2>Database error</h2><p id=\"message\" class=\"error\">"
                    + esc(e.getMessage()) + "</p><p>Is MySQL running and is the isp database reachable?</p>"));
        } catch (Exception e) {
            e.printStackTrace();
            send(ex, 500, layout("Error", "<h2>Something went wrong</h2>"));
        }
    }

    // ------------------------------------------------------------------ actions
    private void doLogin(HttpExchange ex, Map<String, String> f) throws Exception {
        String u = f.getOrDefault("username", "").trim();
        String p = f.getOrDefault("password", "");
        if (u.isEmpty() || p.isEmpty()) { redirect(ex, "/login?err=" + enc("Username and password are required.")); return; }
        if (dao.login(u, p)) {
            String sid = UUID.randomUUID().toString();
            sessions.add(sid);
            ex.getResponseHeaders().add("Set-Cookie", "SID=" + sid + "; Path=/; HttpOnly; SameSite=Strict");
            redirect(ex, "/dashboard");
        } else {
            redirect(ex, "/login?err=" + enc("Wrong Username Or Password....!!"));
        }
    }

    private void addCustomer(HttpExchange ex, Map<String, String> f) throws Exception {
        String name = v(f, "name"), contact = v(f, "contact"), address = v(f, "address");
        String sex = v(f, "sex"), purpose = v(f, "purpose"), plan = v(f, "plan");
        String err = Validation.name(name);
        if (err == null) err = Validation.phone(contact);
        if (err == null && address.isEmpty()) err = "Address is required.";
        if (err == null && plan.isEmpty()) err = "Please select a plan.";
        if (err == null && !dao.planNameExists(plan)) err = "Selected plan does not exist.";
        if (err != null) { redirect(ex, "/customers?err=" + enc(err)); return; }
        dao.addCustomer(name, contact, sex, purpose, address, plan);
        redirect(ex, "/customers?ok=" + enc("Successfully Customer Added.....!!!"));
    }

    private void addPlan(HttpExchange ex, Map<String, String> f) throws Exception {
        String name = v(f, "name"), speed = v(f, "speed"), cost = v(f, "cost"), duration = v(f, "duration");
        String err = Validation.name(name);
        if (err == null) err = Validation.positiveInt(speed, "Speed");
        if (err == null) err = Validation.positiveInt(cost, "Cost");
        if (err == null) err = Validation.positiveInt(duration, "Duration");
        if (err == null && dao.planNameExists(name)) err = "A plan with this name already exists.";
        if (err != null) { redirect(ex, "/plans?err=" + enc(err)); return; }
        dao.addPlan(name, speed, Integer.parseInt(cost), duration);
        redirect(ex, "/plans?ok=" + enc("Successfully Plan Added.....!!!"));
    }

    private void deletePlan(HttpExchange ex, Map<String, String> f) throws Exception {
        String err = Validation.positiveInt(v(f, "id"), "Plan id");
        if (err != null) { redirect(ex, "/plans?err=" + enc(err)); return; }
        if (dao.deletePlan(Integer.parseInt(v(f, "id")))) redirect(ex, "/plans?ok=" + enc("Plan deleted."));
        else redirect(ex, "/plans?err=" + enc("Plan is assigned to customers and cannot be deleted."));
    }

    private void addComplaint(HttpExchange ex, Map<String, String> f) throws Exception {
        String text = v(f, "complaint"), date = v(f, "date");
        String err = text.length() < 3 ? "Complaint must be at least 3 characters." : null;
        if (err == null && text.length() > 255) err = "Complaint is too long (max 255).";
        if (err == null) err = Validation.date(date, "Date");
        if (err != null) { redirect(ex, "/complaints?err=" + enc(err)); return; }
        dao.addComplaint(text, date);
        redirect(ex, "/complaints?ok=" + enc("Complaint registered."));
    }

    private void solveComplaint(HttpExchange ex, Map<String, String> f) throws Exception {
        String err = Validation.positiveInt(v(f, "id"), "Complaint id");
        if (err != null) { redirect(ex, "/complaints?err=" + enc(err)); return; }
        dao.solveComplaint(Integer.parseInt(v(f, "id")));
        redirect(ex, "/complaints?ok=" + enc("Complaint marked as Solved."));
    }

    private void addEmployee(HttpExchange ex, Map<String, String> f) throws Exception {
        String name = v(f, "name"), contact = v(f, "contact"), join = v(f, "joinDate"), address = v(f, "address");
        String err = Validation.name(name);
        if (err == null) err = Validation.phone(contact);
        if (err == null) err = Validation.date(join, "Join date");
        if (err == null && address.isEmpty()) err = "Address is required.";
        if (err != null) { redirect(ex, "/employees?err=" + enc(err)); return; }
        dao.addEmployee(name, contact, join, address);
        redirect(ex, "/employees?ok=" + enc("Successfully Employee Added.....!!!"));
    }

    private void setLeave(HttpExchange ex, Map<String, String> f) throws Exception {
        String err = Validation.positiveInt(v(f, "id"), "Employee id");
        if (err == null) err = Validation.date(v(f, "leaveDate"), "Leave date");
        if (err != null) { redirect(ex, "/employees?err=" + enc(err)); return; }
        dao.setLeaveDate(Integer.parseInt(v(f, "id")), v(f, "leaveDate"));
        redirect(ex, "/employees?ok=" + enc("Leave date updated."));
    }

    /** NEW FEATURE: record a payment. Blank amount = the customer's plan cost. */
    private void addPayment(HttpExchange ex, Map<String, String> f) throws Exception {
        String cust = v(f, "customerId"), amountText = v(f, "amount"), method = v(f, "method"), date = v(f, "paidOn");
        String err = Validation.positiveInt(cust, "Customer");
        if (err == null && !dao.customerExists(Integer.parseInt(cust))) err = "Customer not found.";
        if (err == null && !Set.of("Cash", "UPI", "Card", "NetBanking").contains(method)) err = "Invalid payment method.";
        if (err == null) err = Validation.date(date, "Payment date");
        if (err == null && date.compareTo(LocalDate.now().toString()) > 0) err = "Payment date cannot be in the future.";
        int amount = 0;
        if (err == null) {
            if (amountText.isEmpty()) {
                Integer cost = dao.planCostForCustomer(Integer.parseInt(cust));
                if (cost == null) err = "Customer has no valid plan - please enter the amount.";
                else amount = cost;
            } else {
                err = Validation.positiveInt(amountText, "Amount");
                if (err == null) amount = Integer.parseInt(amountText);
            }
        }
        if (err != null) { redirect(ex, "/payments?err=" + enc(err)); return; }
        dao.addPayment(Integer.parseInt(cust), amount, method, date);
        redirect(ex, "/payments?ok=" + enc("Payment of Rs. " + amount + " recorded."));
    }

    // ------------------------------------------------------------------ pages
    private String loginPage(String err) {
        return layoutNoNav("Login", "<div class=\"card login\"><h2>ISP Admin Login</h2>"
                + flash(null, err)
                + "<form method=\"post\" action=\"/login\" id=\"login-form\">"
                + "<label>Username <input id=\"username\" name=\"username\" type=\"text\"></label>"
                + "<label>Password <input id=\"password\" name=\"password\" type=\"password\"></label>"
                + "<button id=\"login-btn\" type=\"submit\">Login</button></form></div>");
    }

    private String dashboard() throws SQLException {
        return layout("Dashboard", "<h2>Dashboard</h2><div class=\"stats\">"
                + stat("stat-customers", "Customers", dao.countOf("customer"))
                + stat("stat-plans", "Plans", dao.countOf("plan"))
                + stat("stat-employees", "Employees", dao.countOf("employee"))
                + stat("stat-open-complaints", "Open complaints", dao.openComplaints())
                + stat("stat-revenue", "Revenue collected (Rs.)", dao.totalCollected())
                + "</div>");
    }

    private String customersPage(Map<String, String> q) throws SQLException {
        StringBuilder plans = new StringBuilder("<option value=\"\">-- select plan --</option>");
        for (String[] p : dao.plans()) plans.append("<option value=\"").append(esc(p[1])).append("\">")
                .append(esc(p[1])).append("</option>");
        String form = "<form method=\"post\" action=\"/customers\" id=\"customer-form\">"
                + input("name", "Name", "text") + input("contact", "Contact (10 digits)", "text")
                + select("sex", "Sex", "MALE", "FEMALE", "OTHER")
                + select("purpose", "Purpose", "INDIVIDUAL", "BUSINESS")
                + input("address", "Address", "text")
                + "<label>Plan <select id=\"plan\" name=\"plan\">" + plans + "</select></label>"
                + "<button id=\"add-customer-btn\" type=\"submit\">Add Customer</button></form>";
        return layout("Customers", "<h2>Customers</h2>" + flash(q.get("ok"), q.get("err")) + "<div class=\"card\">" + form + "</div>"
                + table("customer-table", new String[]{"ID", "Name", "Contact", "Sex", "Purpose", "Address", "Plan"}, toObjs(dao.customers())));
    }

    private String plansPage(Map<String, String> q) throws SQLException {
        String form = "<form method=\"post\" action=\"/plans\" id=\"plan-form\">"
                + input("name", "Plan name", "text") + input("speed", "Speed (Mbps)", "text")
                + input("cost", "Cost (Rs.)", "text") + input("duration", "Duration (months)", "text")
                + "<button id=\"add-plan-btn\" type=\"submit\">Add Plan</button></form>";
        List<Object[]> rows = new java.util.ArrayList<>();
        for (String[] p : dao.plans()) {
            rows.add(new Object[]{p[0], p[1], p[2], p[3], p[4],
                    new Raw("<form method=\"post\" action=\"/plans/delete\"><input type=\"hidden\" name=\"id\" value=\""
                            + esc(p[0]) + "\"><button class=\"delete-plan\" type=\"submit\">Delete</button></form>")});
        }
        return layout("Plans", "<h2>Plans</h2>" + flash(q.get("ok"), q.get("err")) + "<div class=\"card\">" + form + "</div>"
                + table("plan-table", new String[]{"ID", "Plan", "Speed", "Cost", "Duration", "Action"}, rows));
    }

    private String complaintsPage(Map<String, String> q) throws SQLException {
        String form = "<form method=\"post\" action=\"/complaints\" id=\"complaint-form\">"
                + "<label>Complaint <textarea id=\"complaint\" name=\"complaint\" rows=\"3\"></textarea></label>"
                + "<label>Date <input id=\"date\" name=\"date\" type=\"text\" value=\"" + LocalDate.now() + "\"></label>"
                + "<button id=\"add-complaint-btn\" type=\"submit\">Add Complaint</button></form>";
        List<Object[]> rows = new java.util.ArrayList<>();
        for (String[] c : dao.complaints()) {
            boolean solved = "Solved".equals(c[3]);
            rows.add(new Object[]{c[0], c[1], c[2], solved ? "Solved" : "Pending",
                    solved ? "" : new Raw("<form method=\"post\" action=\"/complaints/solve\"><input type=\"hidden\" name=\"id\" value=\""
                            + esc(c[0]) + "\"><button class=\"solve-complaint\" type=\"submit\">Mark Solved</button></form>")});
        }
        return layout("Complaints", "<h2>Complaints</h2>" + flash(q.get("ok"), q.get("err")) + "<div class=\"card\">" + form + "</div>"
                + table("complaint-table", new String[]{"ID", "Complaint", "Date", "Status", "Action"}, rows));
    }

    private String employeesPage(Map<String, String> q) throws SQLException {
        String form = "<form method=\"post\" action=\"/employees\" id=\"employee-form\">"
                + input("name", "Name", "text") + input("contact", "Contact (10 digits)", "text")
                + input("joinDate", "Join date (yyyy-mm-dd)", "text") + input("address", "Address", "text")
                + "<button id=\"add-employee-btn\" type=\"submit\">Add Employee</button></form>";
        StringBuilder opts = new StringBuilder();
        List<String[]> emps = dao.employees();
        for (String[] e : emps) opts.append("<option value=\"").append(esc(e[0])).append("\">")
                .append(esc(e[0] + " - " + e[1])).append("</option>");
        String leave = "<form method=\"post\" action=\"/employees/leave\" id=\"leave-form\">"
                + "<label>Employee <select id=\"leaveEmployee\" name=\"id\">" + opts + "</select></label>"
                + input("leaveDate", "Leave date (yyyy-mm-dd)", "text")
                + "<button id=\"set-leave-btn\" type=\"submit\">Set Leave Date</button></form>";
        return layout("Employees", "<h2>Employees</h2>" + flash(q.get("ok"), q.get("err")) + "<div class=\"card\">" + form + "</div>"
                + "<div class=\"card\"><h3>Mark employee as left</h3>" + leave + "</div>"
                + table("employee-table", new String[]{"ID", "Name", "Contact", "Join date", "Address", "Leave date"}, toObjs(emps)));
    }

    private String paymentsPage(Map<String, String> q) throws SQLException {
        StringBuilder opts = new StringBuilder("<option value=\"\">-- select customer --</option>");
        for (String[] c : dao.customers()) opts.append("<option value=\"").append(esc(c[0])).append("\">")
                .append(esc(c[0] + " - " + c[1] + " (" + (c[6] == null ? "no plan" : c[6]) + ")")).append("</option>");
        String filter = q.getOrDefault("q", "");
        String form = "<form method=\"post\" action=\"/payments\" id=\"payment-form\">"
                + "<label>Customer <select id=\"customerId\" name=\"customerId\">" + opts + "</select></label>"
                + "<label>Amount (Rs.) - leave blank to charge the plan cost <input id=\"amount\" name=\"amount\" type=\"text\"></label>"
                + select("method", "Method", "Cash", "UPI", "Card", "NetBanking")
                + "<label>Paid on (yyyy-mm-dd) <input id=\"paidOn\" name=\"paidOn\" type=\"text\" value=\"" + LocalDate.now() + "\"></label>"
                + "<button id=\"add-payment-btn\" type=\"submit\">Record Payment</button></form>";
        String search = "<form method=\"get\" action=\"/payments\" id=\"payment-search-form\">"
                + "<label>Search by customer name <input id=\"search\" name=\"q\" type=\"text\" value=\"" + esc(filter) + "\"></label>"
                + "<button id=\"search-btn\" type=\"submit\">Search</button></form>";
        List<String[]> pays = dao.payments(filter);
        long shown = 0;
        for (String[] p : pays) shown += Long.parseLong(p[3]);
        return layout("Payments", "<h2>Billing &amp; Payments</h2>" + flash(q.get("ok"), q.get("err"))
                + "<div class=\"card\">" + form + "</div><div class=\"card\">" + search + "</div>"
                + "<p>Total of listed payments: Rs. <strong id=\"payments-total\">" + shown + "</strong></p>"
                + table("payment-table", new String[]{"Payment ID", "Customer ID", "Customer", "Amount", "Method", "Paid on"}, toObjs(pays)));
    }

    // ------------------------------------------------------------------ html helpers
    /** Marks a cell as trusted markup built by this class (never user input). */
    private record Raw(String html) {}

    private static List<Object[]> toObjs(List<String[]> in) {
        List<Object[]> out = new java.util.ArrayList<>();
        for (String[] r : in) out.add(r.clone());
        return out;
    }

    private static String table(String id, String[] headers, List<Object[]> rows) {
        StringBuilder sb = new StringBuilder("<table id=\"" + id + "\"><thead><tr>");
        for (String h : headers) sb.append("<th>").append(esc(h)).append("</th>");
        sb.append("</tr></thead><tbody>");
        for (Object[] r : rows) {
            sb.append("<tr>");
            for (Object c : r) {
                sb.append("<td>").append(c instanceof Raw raw ? raw.html() : esc(c == null ? "" : c.toString())).append("</td>");
            }
            sb.append("</tr>");
        }
        return sb.append("</tbody></table>").toString();
    }

    private static String input(String id, String label, String type) {
        return "<label>" + esc(label) + " <input id=\"" + id + "\" name=\"" + id + "\" type=\"" + type + "\"></label>";
    }

    private static String select(String id, String label, String... options) {
        StringBuilder sb = new StringBuilder("<label>" + esc(label) + " <select id=\"" + id + "\" name=\"" + id + "\">");
        for (String o : options) sb.append("<option value=\"").append(esc(o)).append("\">").append(esc(o)).append("</option>");
        return sb.append("</select></label>").toString();
    }

    private static String stat(String id, String label, long value) {
        return "<div class=\"stat\"><span class=\"num\" id=\"" + id + "\">" + value + "</span><span>" + esc(label) + "</span></div>";
    }

    private static String flash(String ok, String err) {
        if (ok != null) return "<div id=\"message\" class=\"success\">" + esc(ok) + "</div>";
        if (err != null) return "<div id=\"message\" class=\"error\">" + esc(err) + "</div>";
        return "";
    }

    private static String layout(String title, String body) {
        return head(title) + "<nav>"
                + "<a id=\"nav-dashboard\" href=\"/dashboard\">Dashboard</a>"
                + "<a id=\"nav-customers\" href=\"/customers\">Customers</a>"
                + "<a id=\"nav-plans\" href=\"/plans\">Plans</a>"
                + "<a id=\"nav-employees\" href=\"/employees\">Employees</a>"
                + "<a id=\"nav-complaints\" href=\"/complaints\">Complaints</a>"
                + "<a id=\"nav-payments\" href=\"/payments\">Payments</a>"
                + "<a id=\"nav-logout\" href=\"/logout\" class=\"right\">Logout</a></nav>"
                + "<main>" + body + "</main></body></html>";
    }

    private static String layoutNoNav(String title, String body) {
        return head(title) + "<main>" + body + "</main></body></html>";
    }

    private static String head(String title) {
        return "<!doctype html><html lang=\"en\"><head><meta charset=\"utf-8\"><title>" + esc(title) + " - ISP Manager</title>"
                + "<meta name=\"viewport\" content=\"width=device-width,initial-scale=1\"><style>"
                + "body{font-family:system-ui,Arial,sans-serif;margin:0;background:#f4f6f9;color:#1c2430}"
                + "nav{background:#12365e;display:flex;gap:4px;padding:0 16px;flex-wrap:wrap}"
                + "nav a{color:#fff;text-decoration:none;padding:14px 12px}nav a:hover{background:#1c4d85}nav .right{margin-left:auto}"
                + "main{max-width:1000px;margin:24px auto;padding:0 16px}"
                + ".card{background:#fff;border-radius:8px;padding:16px;margin:12px 0;box-shadow:0 1px 3px rgba(0,0,0,.1)}"
                + ".card form{display:grid;grid-template-columns:repeat(auto-fit,minmax(220px,1fr));gap:12px;align-items:end}"
                + "label{display:flex;flex-direction:column;font-size:13px;gap:4px}"
                + "input,select,textarea{padding:8px;border:1px solid #b9c2cf;border-radius:4px;font-size:14px}"
                + "button{padding:9px 14px;background:#1c6fd1;color:#fff;border:0;border-radius:4px;cursor:pointer;font-size:14px}"
                + "table{width:100%;border-collapse:collapse;background:#fff;border-radius:8px;overflow:hidden;margin-top:12px}"
                + "th,td{padding:8px 10px;border-bottom:1px solid #e3e8ef;text-align:left;font-size:14px}th{background:#e9eef5}"
                + ".success{background:#dff5e3;color:#14602a;padding:10px;border-radius:4px}"
                + ".error{background:#fde3e3;color:#8a1414;padding:10px;border-radius:4px}"
                + ".login{max-width:360px;margin:80px auto}.login form{display:flex;flex-direction:column}"
                + ".stats{display:grid;grid-template-columns:repeat(auto-fit,minmax(180px,1fr));gap:12px}"
                + ".stat{background:#fff;border-radius:8px;padding:16px;display:flex;flex-direction:column;box-shadow:0 1px 3px rgba(0,0,0,.1)}"
                + ".num{font-size:28px;font-weight:700}"
                + "</style></head><body>";
    }

    // ------------------------------------------------------------------ plumbing
    static String esc(String s) {
        if (s == null) return "";
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;").replace("'", "&#39;");
    }

    private static String enc(String s) { return URLEncoder.encode(s, StandardCharsets.UTF_8); }

    private static String v(Map<String, String> f, String key) { return f.getOrDefault(key, "").trim(); }

    private static Map<String, String> parse(String raw) {
        Map<String, String> m = new HashMap<>();
        if (raw == null || raw.isEmpty()) return m;
        for (String pair : raw.split("&")) {
            int i = pair.indexOf('=');
            String k = i < 0 ? pair : pair.substring(0, i);
            String val = i < 0 ? "" : pair.substring(i + 1);
            m.put(URLDecoder.decode(k, StandardCharsets.UTF_8), URLDecoder.decode(val, StandardCharsets.UTF_8));
        }
        return m;
    }

    private String sessionId(HttpExchange ex) {
        String cookie = ex.getRequestHeaders().getFirst("Cookie");
        if (cookie == null) return null;
        for (String part : cookie.split(";")) {
            String p = part.trim();
            if (p.startsWith("SID=")) return p.substring(4);
        }
        return null;
    }

    private boolean isAuthed(HttpExchange ex) {
        String sid = sessionId(ex);
        return sid != null && sessions.contains(sid);
    }

    private static void send(HttpExchange ex, int status, String html) throws IOException {
        byte[] b = html.getBytes(StandardCharsets.UTF_8);
        ex.getResponseHeaders().set("Content-Type", "text/html; charset=utf-8");
        ex.sendResponseHeaders(status, b.length);
        ex.getResponseBody().write(b);
        ex.close();
    }

    private static void redirect(HttpExchange ex, String to) throws IOException {
        ex.getResponseHeaders().set("Location", to);
        ex.sendResponseHeaders(303, -1);
        ex.close();
    }

    private static void notFound(HttpExchange ex) throws IOException {
        send(ex, 404, layout("Not found", "<h2>404 - Page not found</h2>"));
    }
}
