import java.sql.*;
Class.forName("org.postgresql.Driver");
java.sql.Connection c = DriverManager.getConnection("jdbc:postgresql://localhost:5432/novel_generator", "postgres", "123456");
java.sql.Statement s = c.createStatement();
String[] tables = {"novel_parse_job","novel_parse_chapter","novel_parse_character","novel_parse_log","novel_parse_chapter_rag"};
for (String t : tables) {
  java.sql.ResultSet rs = s.executeQuery("SELECT COUNT(*) FROM " + t);
  rs.next();
  System.out.println(t + " count=" + rs.getInt(1));
}
System.out.println("--- recent jobs ---");
java.sql.ResultSet rs = s.executeQuery("SELECT id, project_id, stage, status, start_time, end_time, current_stage FROM novel_parse_job ORDER BY id DESC LIMIT 3");
while (rs.next()) {
  System.out.println("id=" + rs.getLong(1) + " pid=" + rs.getLong(2) + " stage=" + rs.getString(3) + " status=" + rs.getShort(4) + " start=" + rs.getTimestamp(5) + " end=" + rs.getTimestamp(6) + " cur=" + rs.getString(7));
}
c.close();
/exit
