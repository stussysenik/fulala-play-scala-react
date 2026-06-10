package fulax.db

import java.sql.Connection
import fulax.schema.{SchemaDef, TableDef}

/**
 * Declarative schema migration, Convex-style: you declare the schema you
 * want, `ensure` makes the database match. Every statement is idempotent
 * (IF NOT EXISTS), so running it at every boot is safe — there is no
 * separate "migration files" workflow to forget.
 *
 * Supported evolution: new tables, new hot columns, new indexes. Destructive
 * changes (drops, type changes) are deliberately NOT automated — those are
 * rare, dangerous, and deserve a human-written statement.
 */
object SchemaSync {

  def ensure(db: Database, schema: SchemaDef): Unit =
    db.withTransaction { conn =>
      schema.tables.foreach(ensureTable(conn, _))
    }

  private def ensureTable(conn: Connection, t: TableDef): Unit = {
    execute(conn, createTableSql(t))
    // New hot columns on an existing table: additive, nullable-by-necessity
    // for existing rows unless a default could apply — we keep it simple and
    // add them as nullable; tightening comes with a manual migration.
    t.columns.foreach { c =>
      execute(
        conn,
        s"ALTER TABLE ${t.name} ADD COLUMN IF NOT EXISTS ${columnSql(c, forAlter = true)}"
      )
    }
    t.indexes.foreach { idx =>
      val unique = if (idx.unique) "UNIQUE " else ""
      execute(
        conn,
        s"CREATE ${unique}INDEX IF NOT EXISTS ${idx.name(t.name)} ON ${t.name} (${idx.columns.mkString(", ")})"
      )
    }
  }

  private[db] def createTableSql(t: TableDef): String = {
    val hot = t.columns.map(c => "  " + columnSql(c, forAlter = false))
    val all = Vector(
      "  id uuid PRIMARY KEY DEFAULT gen_random_uuid()",
      "  doc jsonb NOT NULL DEFAULT '{}'::jsonb",
      "  created_at timestamptz NOT NULL DEFAULT now()",
      "  updated_at timestamptz NOT NULL DEFAULT now()"
    ) ++ hot
    s"CREATE TABLE IF NOT EXISTS ${t.name} (\n${all.mkString(",\n")}\n)"
  }

  private def columnSql(c: fulax.schema.Column, forAlter: Boolean): String = {
    // ALTER ADD COLUMN on a populated table cannot be NOT NULL without a
    // default, so added columns arrive nullable regardless of declaration.
    val notNull = if (!c.nullable && !forAlter) " NOT NULL" else ""
    val unique  = if (c.unique) " UNIQUE" else ""
    s"${c.name} ${c.tpe.sql}$notNull$unique"
  }

  private def execute(conn: Connection, sql: String): Unit = {
    val st = conn.createStatement()
    try st.execute(sql)
    finally st.close()
  }
}
