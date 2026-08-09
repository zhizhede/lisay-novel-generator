import java.sql.*;
Class.forName("org.postgresql.Driver");
java.sql.Connection c = DriverManager.getConnection("jdbc:postgresql://localhost:5432/novel_generator", "postgres", "123456");
java.sql.Statement s = c.createStatement();
long jobId = 2086109687628632066L;
java.sql.ResultSet rs = s.executeQuery("SELECT id, project_id, file_name, length(file_name), file_size, file_encoding, length(file_encoding), file_sha256, length(file_sha256), error_message, length(error_message), result_summary, length(COALESCE(result_summary, '')), config FROM novel_parse_job WHERE id=" + jobId);
if (rs.next()) {
  System.out.println("id=" + rs.getLong(1));
  System.out.println("project_id=" + rs.getLong(2));
  System.out.println("file_name=[" + rs.getString(3) + "] len=" + rs.getInt(4));
  System.out.println("file_size=" + rs.getLong(5));
  System.out.println("file_encoding=[" + rs.getString(6) + "] len=" + rs.getInt(7));
  System.out.println("file_sha256=[" + rs.getString(8) + "] len=" + rs.getInt(9));
  System.out.println("error_message_len=" + rs.getInt(11));
  System.out.println("error_message first 200=[" + rs.getString(10) + "]");
  System.out.println("result_summary_len=" + rs.getInt(13));
  System.out.println("config=" + rs.getString(14));
}
c.close();
/exit
