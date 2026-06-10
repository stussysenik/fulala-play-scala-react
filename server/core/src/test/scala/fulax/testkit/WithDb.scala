package fulax.testkit

import io.zonky.test.db.postgres.embedded.EmbeddedPostgres
import org.scalatest.{BeforeAndAfterAll, Suite}

import fulax.db.{Database, Tx}
import fulax.schema.SchemaDef
import play.api.libs.json.JsObject

/**
 * Boots a REAL Postgres for the suite — zonky downloads platform-native
 * binaries, so no Docker is required (works on this laptop and in CI alike).
 * One instance per suite keeps tests honest about transactional behaviour
 * while staying fast (~1s boot, amortised).
 */
trait WithDb extends BeforeAndAfterAll { this: Suite =>

  private var pg: EmbeddedPostgres = scala.compiletime.uninitialized
  protected var db: Database       = scala.compiletime.uninitialized

  /** Override with the schema under test. */
  protected def schema: SchemaDef

  override def beforeAll(): Unit = {
    super.beforeAll()
    pg = EmbeddedPostgres.start()
    db = Database.fromDataSource(pg.getPostgresDatabase)
    fulax.db.SchemaSync.ensure(db, schema)
  }

  override def afterAll(): Unit = {
    try {
      if (db != null) db.close()
      if (pg != null) pg.close()
    } finally super.afterAll()
  }

  protected def tx[A](f: Tx => A): A =
    db.withTransaction(conn => f(new Tx(conn, schema)))

  protected def readTx[A](f: Tx => A): A =
    db.withReadOnly(conn => f(new Tx(conn, schema)))

  protected def insert(table: String, fields: JsObject): JsObject =
    tx(_.insert(table, fields))
}
