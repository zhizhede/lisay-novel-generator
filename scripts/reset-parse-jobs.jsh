Class.forName("org.postgresql.Driver")
import java.sql.*
var c = DriverManager.getConnection("jdbc:postgresql://localhost:5432/novel_generator", "postgres", "123456")
c.setAutoCommit(false)
var s = c.createStatement()

/exit
