import java.sql.*;

public class ResetParseJobs {
    public static void main(String[] args) throws Exception {
        Class.forName("org.postgresql.Driver");
        String url = "jdbc:postgresql://localhost:5432/novel_generator";
        String user = "postgres";
        String pwd  = "123456";
        try (Connection c = DriverManager.getConnection(url, user, pwd)) {
            c.setAutoCommit(false);
            try (Statement s = c.createStatement()) {
                // 软删除所有项目=1 的解析任务（释放 partial unique index）
                int u1 = s.executeUpdate("UPDATE novel_parse_job SET deleted=1, update_time=NOW() WHERE deleted=0 AND project_id=1");
                System.out.println("soft-deleted jobs=" + u1);
                // 同步软删除子表，避免孤立数据
                String[] childTables = {
                    "novel_parse_chapter",
                    "novel_parse_character",
                    "novel_parse_log",
                    "novel_parse_chapter_rag",
                };
                for (String t : childTables) {
                    int u = s.executeUpdate("UPDATE " + t + " SET deleted=1 WHERE deleted=0");
                    System.out.println("soft-deleted " + t + " rows=" + u);
                }
                // 查剩余 deleted=0 的同 file_name 记录（确认释放）
                ResultSet rs = s.executeQuery("SELECT id, file_name FROM novel_parse_job WHERE deleted=0 AND project_id=1 ORDER BY id");
                while (rs.next()) {
                    System.out.println("active id=" + rs.getLong(1) + " file=" + rs.getString(2));
                }
                c.commit();
            }
        }
    }
}
