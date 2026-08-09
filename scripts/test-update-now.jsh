import java.sql.*;
Class.forName("org.postgresql.Driver");
java.sql.Connection c = DriverManager.getConnection("jdbc:postgresql://localhost:5432/novel_generator", "postgres", "123456");
java.sql.Statement s = c.createStatement();
long jobId = 2086109687628632066L;
try {
  int u = s.executeUpdate("UPDATE novel_parse_job SET error_code='NOVEL_PARSE_STAGE_EXCEPTION', error_message='test', stage='FAILED', current_stage='FAILED', status=4, update_time=NOW() WHERE id=" + jobId);
  System.out.println("UPDATE OK rows=" + u);
} catch (Exception e) {
  System.out.println("UPDATE error: " + e.getMessage());
}
c.close();
/exit
