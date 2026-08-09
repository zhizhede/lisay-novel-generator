import java.sql.*;
Class.forName("org.postgresql.Driver");
java.sql.Connection c = DriverManager.getConnection("jdbc:postgresql://localhost:5432/novel_generator", "postgres", "123456");
java.sql.Statement s = c.createStatement();
java.sql.ResultSet rs = s.executeQuery("SELECT id, stage, status, progress, current_stage, total_chapters, total_characters, error_code, error_message, version, deleted FROM novel_parse_job ORDER BY id DESC LIMIT 3");
while (rs.next()) {
  System.out.println("id=" + rs.getLong(1) + " stage=" + rs.getString(2) + " status=" + rs.getShort(3) + " prog=" + rs.getShort(4) + " cur=" + rs.getString(5) + " chap=" + rs.getInt(6) + " char=" + rs.getInt(7) + " errCode=" + rs.getString(8) + " errMsg=" + rs.getString(9) + " ver=" + rs.getInt(10) + " del=" + rs.getShort(11));
}
c.close();
/exit
