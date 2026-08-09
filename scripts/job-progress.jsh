import java.sql.*;
Class.forName("org.postgresql.Driver");
java.sql.Connection c = DriverManager.getConnection("jdbc:postgresql://localhost:5432/novel_generator", "postgres", "123456");
java.sql.Statement s = c.createStatement();
long jobId = 2086109687628632066L;
java.sql.ResultSet rs = s.executeQuery("SELECT id, stage, status, current_stage, progress, version, deleted, error_code, error_message, start_time, end_time FROM novel_parse_job WHERE id=" + jobId);
if (rs.next()) {
  System.out.println("id=" + rs.getLong(1) + " stage=" + rs.getString(2) + " status=" + rs.getShort(3) + " cur=" + rs.getString(4) + " prog=" + rs.getShort(5) + " ver=" + rs.getInt(6) + " del=" + rs.getShort(7) + " errCode=" + rs.getString(8) + " errMsg=" + rs.getString(9) + " start=" + rs.getTimestamp(10) + " end=" + rs.getTimestamp(11));
}
System.out.println("--- chapters ---");
rs = s.executeQuery("SELECT COUNT(*) FROM novel_parse_chapter WHERE job_id=" + jobId + " AND deleted=0");
rs.next();
System.out.println("chapters=" + rs.getInt(1));
System.out.println("--- characters ---");
rs = s.executeQuery("SELECT COUNT(*) FROM novel_parse_character WHERE job_id=" + jobId + " AND deleted=0");
rs.next();
System.out.println("characters=" + rs.getInt(1));
System.out.println("--- logs ---");
rs = s.executeQuery("SELECT COUNT(*) FROM novel_parse_log WHERE job_id=" + jobId + " AND deleted=0");
rs.next();
System.out.println("logs=" + rs.getInt(1));
c.close();
/exit
