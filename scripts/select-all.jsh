import java.sql.*;
Class.forName("org.postgresql.Driver");
java.sql.Connection c = DriverManager.getConnection("jdbc:postgresql://localhost:5432/novel_generator", "postgres", "123456");
java.sql.Statement s = c.createStatement();
long jobId = 2086109687628632066L;
// 列出所有字段
java.sql.ResultSet rs = s.executeQuery("SELECT column_name, data_type FROM information_schema.columns WHERE table_name='novel_parse_job' ORDER BY ordinal_position");
while (rs.next()) {
  System.out.println(rs.getString(1) + " : " + rs.getString(2));
}
System.out.println("---");
try {
  rs = s.executeQuery("SELECT * FROM novel_parse_job WHERE id=" + jobId);
  if (rs.next()) {
    System.out.println("SELECT * OK");
  } else {
    System.out.println("SELECT * no row");
  }
} catch (Exception e) {
  System.out.println("SELECT * error: " + e.getMessage());
}
c.close();
/exit
