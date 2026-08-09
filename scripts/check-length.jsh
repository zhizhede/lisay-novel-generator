import java.sql.*;
Class.forName("org.postgresql.Driver");
java.sql.Connection c = DriverManager.getConnection("jdbc:postgresql://localhost:5432/novel_generator", "postgres", "123456");
java.sql.Statement s = c.createStatement();
long jobId = 2086109687628632066L;
java.sql.ResultSet rs = s.executeQuery("SELECT id, stage, current_stage, status, error_code, length(stage), length(current_stage), length(error_code) FROM novel_parse_job WHERE id=" + jobId);
if (rs.next()) {
  System.out.println("id=" + rs.getLong(1));
  System.out.println("stage=[" + rs.getString(2) + "] len=" + rs.getInt(6));
  System.out.println("cur=[" + rs.getString(3) + "] len=" + rs.getInt(7));
  System.out.println("status=" + rs.getInt(4));
  System.out.println("errCode=[" + rs.getString(5) + "] len=" + rs.getInt(8));
}
c.close();
/exit
