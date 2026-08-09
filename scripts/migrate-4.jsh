import java.sql.*;
Class.forName("org.postgresql.Driver");
java.sql.Connection c = DriverManager.getConnection("jdbc:postgresql://localhost:5432/novel_generator", "postgres", "123456");
java.sql.Statement s = c.createStatement();
try {
  s.executeUpdate("ALTER TABLE novel_parse_job ALTER COLUMN stage TYPE VARCHAR(64), ALTER COLUMN current_stage TYPE VARCHAR(64), ALTER COLUMN error_code TYPE VARCHAR(64)");
  System.out.println("ALTER OK");
} catch (Exception e) {
  System.out.println("ALTER error: " + e.getMessage());
}
java.sql.ResultSet rs = s.executeQuery("SELECT column_name, character_maximum_length FROM information_schema.columns WHERE table_name='novel_parse_job' AND column_name IN ('stage','current_stage','error_code','file_encoding','file_name') ORDER BY column_name");
while (rs.next()) {
  System.out.println(rs.getString(1) + " : max_len=" + rs.getInt(2));
}
c.close();
/exit
