import java.sql.*;
Class.forName("org.postgresql.Driver");
java.sql.Connection c = DriverManager.getConnection("jdbc:postgresql://localhost:5432/novel_generator", "postgres", "123456");
java.sql.Statement s = c.createStatement();
java.sql.ResultSet rs = s.executeQuery("SELECT id, project_id, stage, status, version, deleted, error_code, error_message, current_stage FROM novel_parse_job ORDER BY id DESC LIMIT 3");
while (rs.next()) {
  System.out.println("id=" + rs.getLong(1) + " pid=" + rs.getLong(2) + " stage=" + rs.getString(3) + " status=" + rs.getShort(4) + " ver=" + rs.getInt(5) + " del=" + rs.getShort(6) + " err_code=" + rs.getString(7) + " err_msg=" + rs.getString(8) + " cur=" + rs.getString(9));
}
c.close();
/exit
