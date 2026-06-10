package fulax.db

import java.sql.Connection
import com.zaxxer.hikari.{HikariConfig, HikariDataSource}

/**
 * Connection management for Fulax.
 *
 * Plain JDBC + Hikari, no ORM: the Fulax layer generates every SQL statement
 * itself (see Tx/SchemaSync), so an ORM would only blur ownership of the SQL.
 */
final class Database private (private val ds: HikariDataSource) extends AutoCloseable {

  /** Runs `f` in a transaction: commit on success, rollback on any throw. */
  def withTransaction[A](f: Connection => A): A = {
    val conn = ds.getConnection()
    try {
      conn.setAutoCommit(false)
      val result =
        try f(conn)
        catch {
          case e: Throwable =>
            conn.rollback()
            throw e
        }
      conn.commit()
      result
    } finally conn.close()
  }

  /** Read-only transaction — queries can never write, enforced by Postgres itself. */
  def withReadOnly[A](f: Connection => A): A = {
    val conn = ds.getConnection()
    try {
      conn.setAutoCommit(false)
      conn.setReadOnly(true)
      try f(conn)
      finally {
        conn.rollback() // nothing to keep; releases snapshot
        conn.setReadOnly(false)
      }
    } finally conn.close()
  }

  override def close(): Unit = ds.close()
}

object Database {

  /** Accepts `postgres://user:pass@host:port/db` (the .env shape) or a raw JDBC URL. */
  def fromUrl(url: String, maxPoolSize: Int = 8): Database = {
    val cfg = new HikariConfig()
    if (url.startsWith("jdbc:")) cfg.setJdbcUrl(url)
    else {
      val uri      = java.net.URI.create(url)
      val userInfo = Option(uri.getUserInfo).map(_.split(":", 2)).getOrElse(Array.empty[String])
      val port     = if (uri.getPort == -1) 5432 else uri.getPort
      cfg.setJdbcUrl(s"jdbc:postgresql://${uri.getHost}:$port${uri.getPath}")
      userInfo.lift(0).foreach(cfg.setUsername)
      userInfo.lift(1).foreach(cfg.setPassword)
    }
    cfg.setMaximumPoolSize(maxPoolSize)
    // Lazy init: the pool starts even if Postgres is down, and connects on
    // first use — the app must boot (and serve /healthz) without a database.
    cfg.setInitializationFailTimeout(-1)
    // Fail fast when the database is down (Hikari's default is 30s).
    cfg.setConnectionTimeout(5000)
    new Database(new HikariDataSource(cfg))
  }

  /** Wraps an existing DataSource (used by tests with embedded Postgres). */
  def fromDataSource(ds: javax.sql.DataSource): Database = {
    val cfg = new HikariConfig()
    cfg.setDataSource(ds)
    cfg.setMaximumPoolSize(4)
    new Database(new HikariDataSource(cfg))
  }
}
