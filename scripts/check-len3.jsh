import java.sql.*;
Class.forName("org.postgresql.Driver");
java.sql.Connection c = DriverManager.getConnection("jdbc:postgresql://localhost:5432/novel_generator", "postgres", "123456");
java.sql.Statement s = c.createStatement();
long jobId = 2086109687628632066L;
java.sql.ResultSet rs = s.executeQuery("SELECT id, file_name, length(file_name), file_size, file_encoding, length(file_encoding), file_sha256, length(file_sha256), length(error_message), length(COALESCE(result_summary, '')) FROM novel_parse_job WHERE id=" + jobId);
if (rs.next()) {
  System.out.println("id=" + rs.getLong(1));
  System.out.println("file_name=[" + rs.getString(2) + "] len=" + rs.getInt(3));
  System.out.println("file_size=" + rs.getLong(4));
  System.out.println("file_encoding=[" + rs.getString(5) + "] len=" + rs.getInt(6));
  System.out.println("file_sha256=[" + rs.getString(7) + "] len=" + rs.getInt(8));
  System.out.println("error_message_len=" + rs.getInt(9));
  System.out.println("result_summary_len=" + rs.getInt(10));
}
c.close();
/exit
