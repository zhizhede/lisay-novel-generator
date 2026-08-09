import java.sql.*;
Class.forName("org.postgresql.Driver");
java.sql.Connection c = DriverManager.getConnection("jdbc:postgresql://localhost:5432/novel_generator", "postgres", "123456");
java.sql.Statement s = c.createStatement();
long jobId = 2086109687628632066L;
java.sql.ResultSet rs = s.executeQuery("SELECT id, config, config::text FROM novel_parse_job WHERE id=" + jobId + "::text::json IS NULL");
System.out.println("rows=" + 0);
// 直接拿 text 形式
rs = s.executeQuery("SELECT id, config::text FROM novel_parse_job WHERE id=" + jobId);
if (rs.next()) {
  System.out.println("id=" + rs.getLong(1));
  System.out.println("config=[" + rs.getString(2) + "]");
}
c.close();
/exit
