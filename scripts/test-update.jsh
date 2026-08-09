import java.sql.*;
Class.forName("org.postgresql.Driver");
java.sql.Connection c = DriverManager.getConnection("jdbc:postgresql://localhost:5432/novel_generator", "postgres", "123456");
c.setAutoCommit(true);
java.sql.Statement s = c.createStatement();
long jobId = 2086090372409929729L;
int u = s.executeUpdate("UPDATE novel_parse_job SET stage='CHAPTER_SPLIT', status=1, current_stage='CHAPTER_SPLIT', update_time=NOW() WHERE id=" + jobId + " AND deleted=0");
System.out.println("UPDATE affected=" + u);
java.sql.ResultSet rs = s.executeQuery("SELECT id, stage, status, current_stage FROM novel_parse_job WHERE id=" + jobId);
rs.next();
System.out.println("after: stage=" + rs.getString("stage") + " status=" + rs.getShort("status") + " cur=" + rs.getString("current_stage"));
c.close();
/exit
