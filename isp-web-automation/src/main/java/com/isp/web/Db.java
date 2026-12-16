package com.isp.web;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;

/** MySQL connection helper. Defaults match the original Swing app (localhost / isp / root / empty password). */
public final class Db {
    private Db() {}

    public static String url() {
        return System.getProperty("isp.db.url",
                "jdbc:mysql://localhost:3306/isp?createDatabaseIfNotExist=true&useSSL=false&allowPublicKeyRetrieval=true");
    }

    public static Connection get() throws SQLException {
        return DriverManager.getConnection(url(),
                System.getProperty("isp.db.user", "root"),
                System.getProperty("isp.db.pass", ""));
    }

    /** Creates missing tables (including the new payment table). Safe to run on an existing isp database. */
    public static void initSchema() throws SQLException, IOException {
        String script;
        try (InputStream in = Db.class.getResourceAsStream("/schema.sql")) {
            if (in == null) throw new IOException("schema.sql not found on classpath");
            script = new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
        try (Connection c = get(); Statement st = c.createStatement()) {
            for (String part : script.replaceAll("(?m)^--.*$", "").split(";")) {
                if (!part.isBlank()) st.execute(part.trim());
            }
        }
    }
}
