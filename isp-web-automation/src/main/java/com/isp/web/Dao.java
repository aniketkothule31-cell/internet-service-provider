package com.isp.web;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

/** All SQL lives here. Every query is a PreparedStatement (no string concatenation of user input). */
public class Dao {

    // ---------- generic helpers ----------
    private List<String[]> rows(String sql, Object... params) throws SQLException {
        try (Connection c = Db.get(); PreparedStatement ps = c.prepareStatement(sql)) {
            bind(ps, params);
            try (ResultSet rs = ps.executeQuery()) {
                int n = rs.getMetaData().getColumnCount();
                List<String[]> out = new ArrayList<>();
                while (rs.next()) {
                    String[] r = new String[n];
                    for (int i = 0; i < n; i++) r[i] = rs.getString(i + 1);
                    out.add(r);
                }
                return out;
            }
        }
    }

    private int update(String sql, Object... params) throws SQLException {
        try (Connection c = Db.get(); PreparedStatement ps = c.prepareStatement(sql)) {
            bind(ps, params);
            return ps.executeUpdate();
        }
    }

    private long count(String sql, Object... params) throws SQLException {
        List<String[]> r = rows(sql, params);
        return Long.parseLong(r.get(0)[0]);
    }

    private static void bind(PreparedStatement ps, Object[] params) throws SQLException {
        for (int i = 0; i < params.length; i++) ps.setObject(i + 1, params[i]);
    }

    /** Existing tables use manually typed int IDs (no AUTO_INCREMENT), so the web UI picks MAX+1. */
    private int nextId(String table) throws SQLException {
        return (int) count("SELECT COALESCE(MAX(ID),0)+1 FROM `" + table + "`");
    }

    // ---------- login ----------
    public boolean login(String user, String pass) throws SQLException {
        return !rows("SELECT id FROM admin WHERE username=? AND password=?", user, pass).isEmpty();
    }

    // ---------- customers ----------
    public List<String[]> customers() throws SQLException {
        return rows("SELECT ID, Name, Contact, Sex, Purpose, Address, Plan FROM customer ORDER BY ID");
    }

    public void addCustomer(String name, String contact, String sex, String purpose, String address, String plan)
            throws SQLException {
        update("INSERT INTO customer (ID, Name, Contact, Sex, Purpose, Address, Plan) VALUES (?,?,?,?,?,?,?)",
                nextId("customer"), name, contact, sex, purpose, address, plan);
    }

    public boolean customerExists(int id) throws SQLException {
        return count("SELECT COUNT(*) FROM customer WHERE ID=?", id) > 0;
    }

    // ---------- plans ----------
    public List<String[]> plans() throws SQLException {
        return rows("SELECT ID, PlanName, Speed, Cost, Duration FROM plan ORDER BY ID");
    }

    public boolean planNameExists(String name) throws SQLException {
        return count("SELECT COUNT(*) FROM plan WHERE PlanName=?", name) > 0;
    }

    public void addPlan(String name, String speed, int cost, String duration) throws SQLException {
        update("INSERT INTO plan (ID, PlanName, Speed, Cost, Duration) VALUES (?,?,?,?,?)",
                nextId("plan"), name, speed, cost, duration);
    }

    /** @return false if at least one customer still uses the plan (nothing deleted). */
    public boolean deletePlan(int id) throws SQLException {
        long used = count("SELECT COUNT(*) FROM customer c JOIN plan p ON c.Plan = p.PlanName WHERE p.ID=?", id);
        if (used > 0) return false;
        update("DELETE FROM plan WHERE ID=?", id);
        return true;
    }

    // ---------- complaints ----------
    public List<String[]> complaints() throws SQLException {
        return rows("SELECT ID, Complaint, Date, Action FROM complain ORDER BY ID");
    }

    public void addComplaint(String text, String date) throws SQLException {
        update("INSERT INTO complain (ID, Complaint, Date) VALUES (?,?,?)", nextId("complain"), text, date);
    }

    public void solveComplaint(int id) throws SQLException {
        update("UPDATE complain SET Action='Solved' WHERE ID=?", id);
    }

    // ---------- employees ----------
    public List<String[]> employees() throws SQLException {
        return rows("SELECT ID, Name, Contact, JoinDate, Address, LeaveDate FROM employee ORDER BY ID");
    }

    public void addEmployee(String name, String contact, String joinDate, String address) throws SQLException {
        update("INSERT INTO employee (ID, Name, Contact, JoinDate, Address) VALUES (?,?,?,?,?)",
                nextId("employee"), name, contact, joinDate, address);
    }

    public void setLeaveDate(int id, String date) throws SQLException {
        update("UPDATE employee SET LeaveDate=? WHERE ID=?", date, id);
    }

    // ---------- NEW FEATURE: billing & payments ----------
    /** Plan cost for a customer, or null when the customer has no matching plan. */
    public Integer planCostForCustomer(int customerId) throws SQLException {
        List<String[]> r = rows(
                "SELECT p.Cost FROM customer c JOIN plan p ON c.Plan = p.PlanName WHERE c.ID=? LIMIT 1", customerId);
        return r.isEmpty() ? null : Integer.valueOf(r.get(0)[0]);
    }

    public void addPayment(int customerId, int amount, String method, String paidOn) throws SQLException {
        update("INSERT INTO payment (CustomerID, Amount, Method, PaidOn) VALUES (?,?,?,?)",
                customerId, amount, method, paidOn);
    }

    /** Payment history, newest first, optionally filtered by part of the customer name. */
    public List<String[]> payments(String nameFilter) throws SQLException {
        String sql = "SELECT p.ID, c.ID, c.Name, p.Amount, p.Method, p.PaidOn FROM payment p "
                + "JOIN customer c ON c.ID = p.CustomerID ";
        if (nameFilter == null || nameFilter.isBlank()) {
            return rows(sql + "ORDER BY p.PaidOn DESC, p.ID DESC");
        }
        return rows(sql + "WHERE c.Name LIKE ? ORDER BY p.PaidOn DESC, p.ID DESC", "%" + nameFilter.trim() + "%");
    }

    public long totalCollected() throws SQLException {
        return count("SELECT COALESCE(SUM(Amount),0) FROM payment");
    }

    // ---------- dashboard ----------
    public long countOf(String table) throws SQLException {
        // table name is never user input (fixed set from App)
        return count("SELECT COUNT(*) FROM `" + table + "`");
    }

    public long openComplaints() throws SQLException {
        return count("SELECT COUNT(*) FROM complain WHERE Action IS NULL OR Action<>'Solved'");
    }
}
