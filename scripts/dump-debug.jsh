import java.sql.*;
Class.forName("org.postgresql.Driver");
java.sql.Connection c = DriverManager.getConnection("jdbc:postgresql://localhost:5432/novel_generator", "postgres", "123456");
java.sql.Statement s = c.createStatement();

System.out.println("=== all jobs ===");
java.sql.ResultSet rs = s.executeQuery("SELECT id, project_id, stage, status, version, deleted, start_time, end_time, error_message FROM novel_parse_job ORDER BY id");
while (rs.next()) {
  System.out.println("id=" + rs.getLong(1) + " pid=" + rs.getLong(2) + " stage=" + rs.getString(3) + " status=" + rs.getShort(4) + " ver=" + rs.getInt(5) + " del=" + rs.getShort(6) + " start=" + rs.getTimestamp(7) + " end=" + rs.getTimestamp(8) + " err=" + rs.getString(9));
}

System.out.println("=== log count ===");
rs = s.executeQuery("SELECT COUNT(*) FROM novel_parse_log");
rs.next();
System.out.println("log count=" + rs.getInt(1));

System.out.println("=== chapters count ===");
rs = s.executeQuery("SELECT COUNT(*) FROM novel_parse_chapter");
rs.next();
System.out.println("chap count=" + rs.getInt(1));

System.out.println("=== tmp files on disk ===");
java.io.File tmpDir = new java.io.File("C:\\Users\\ZZDZZ\\AppData\\Local\\Temp\\novel-parse");
System.out.println("dir exists=" + tmpDir.exists() + " isDir=" + tmpDir.isDirectory());
if (tmpDir.exists()) {
  java.io.File[] files = tmpDir.listFiles();
  System.out.println("files=" + (files == null ? 0 : files.length));
  if (files != null) {
    for (java.io.File f : files) {
      System.out.println("  " + f.getName() + " size=" + f.length());
    }
  }
}
java.io.File tmpC = new java.io.File("C:\\tmp\\novel-parse");
System.out.println("C:/tmp dir exists=" + tmpC.exists());
if (tmpC.exists()) {
  java.io.File[] files = tmpC.listFiles();
  System.out.println("C:/tmp files=" + (files == null ? 0 : files.length));
}

c.close();
/exit
