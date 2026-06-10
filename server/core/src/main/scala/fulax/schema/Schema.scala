package fulax.schema

/**
 * The Fulax schema DSL — the Scala mirror of Convex's `schema.ts`.
 *
 * Every Fulax table is HYBRID:
 *   - a few typed, indexed "hot" columns for fields we filter/sort/join on
 *     (price, isAvailable, categoryId, …) — real SQL columns, real integrity;
 *   - one JSONB `doc` column holding the long tail (descriptions in three
 *     languages, modifier trees, theme blobs) — Convex-grade flexibility.
 *
 * Reads merge both sides into a single JSON document, writes split a JSON
 * document back into columns + doc, so application code sees plain documents
 * while Postgres sees real columns where it matters.
 *
 * Every table also gets the implicit system columns:
 *   id uuid PK, doc jsonb, created_at, updated_at
 * (the Fulax equivalents of Convex's `_id` / `_creationTime`).
 */

/** SQL types a hot column may have. Deliberately small — long-tail data belongs in `doc`. */
enum ColumnType(val sql: String) {
  case Text        extends ColumnType("text")
  case Int8        extends ColumnType("bigint")
  case Float8      extends ColumnType("double precision")
  case Numeric     extends ColumnType("numeric(12,2)") // money — never floats
  case Bool        extends ColumnType("boolean")
  case Timestamptz extends ColumnType("timestamptz")
  case Uuid        extends ColumnType("uuid")
}

final case class Column(
    name: String,
    tpe: ColumnType,
    nullable: Boolean = false,
    unique: Boolean = false
) {
  require(Naming.isValid(name), s"Invalid column name: $name")
}

final case class IndexDef(columns: Vector[String], unique: Boolean = false) {
  def name(table: String): String =
    s"idx_${table}_${columns.mkString("_")}"
}

final case class TableDef(
    name: String,
    columns: Vector[Column] = Vector.empty,
    indexes: Vector[IndexDef] = Vector.empty
) {
  require(Naming.isValid(name), s"Invalid table name: $name")
  require(
    columns.map(_.name).distinct.size == columns.size,
    s"Duplicate column in table $name"
  )
  require(
    !columns.exists(c => TableDef.SystemColumns.contains(c.name)),
    s"Table $name redefines a system column (${TableDef.SystemColumns.mkString(", ")})"
  )
  indexes.flatMap(_.columns).foreach { c =>
    require(
      columns.exists(_.name == c) || TableDef.SystemColumns.contains(c),
      s"Index on $name references unknown column $c — indexes need hot columns"
    )
  }

  def index(cols: String*): TableDef = copy(indexes = indexes :+ IndexDef(cols.toVector))
  def uniqueIndex(cols: String*): TableDef =
    copy(indexes = indexes :+ IndexDef(cols.toVector, unique = true))

  def column(name: String): Option[Column] = columns.find(_.name == name)
}

object TableDef {
  val SystemColumns: Set[String] = Set("id", "doc", "created_at", "updated_at")
}

/** A module's complete schema: the unit SchemaSync applies and Tx validates against. */
final case class SchemaDef(tables: Vector[TableDef]) {
  require(
    tables.map(_.name).distinct.size == tables.size,
    "Duplicate table name in schema"
  )
  private val byName = tables.map(t => t.name -> t).toMap
  def table(name: String): Option[TableDef] = byName.get(name)
  def ++(other: SchemaDef): SchemaDef = SchemaDef(tables ++ other.tables)
}

object Naming {
  // snake_case identifiers only; doubles as our SQL-injection guard for DDL,
  // since identifiers (unlike values) cannot be bound as parameters.
  private val Pattern = "^[a-z][a-z0-9_]{0,62}$".r
  def isValid(s: String): Boolean = Pattern.matches(s)
}

/** Sugar so module schemas read like Convex's `defineTable`. */
object dsl {
  def table(name: String)(columns: Column*): TableDef = TableDef(name, columns.toVector)

  def text(name: String): Column        = Column(name, ColumnType.Text)
  def int8(name: String): Column        = Column(name, ColumnType.Int8)
  def float8(name: String): Column      = Column(name, ColumnType.Float8)
  def money(name: String): Column       = Column(name, ColumnType.Numeric)
  def bool(name: String): Column        = Column(name, ColumnType.Bool)
  def timestamptz(name: String): Column = Column(name, ColumnType.Timestamptz)
  def uuid(name: String): Column        = Column(name, ColumnType.Uuid)

  extension (c: Column) {
    def optional: Column = c.copy(nullable = true)
    def uniq: Column     = c.copy(unique = true)
  }
}
