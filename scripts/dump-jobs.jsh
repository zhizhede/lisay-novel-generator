import java.sql.*;
Class.forName("org.postgresql.Driver");
java.sql.Connection c = DriverManager.getConnection("jdbc:postgresql://localhost:5432/novel_generator", "postgres", "123456");
java.sql.Statement s = c.createStatement();
java.sql.ResultSet rs = s.executeQuery("SELECT id, project_id, file_name, encode(convert_to(file_name, 'UTF8'), 'hex') AS name_hex, stage, deleted FROM novel_parse_job ORDER BY id");
while (rs.next()) {
  long id = rs.getLong(1);
  long pid = rs.getLong(2);
  String name = rs.getString(3);
  String hex = rs.getString(4);
  String stage = rs.getString(5);
  short deleted = rs.getShort(6);
  System.out.println("id=" + id + " pid=" + pid + " stage=" + stage + " deleted=" + deleted + " name=[" + name + "] hex=" + hex);
}
c.close();
/exit
