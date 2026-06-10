package fulax.db

import java.sql.{Connection, PreparedStatement, ResultSet}
import java.time.{Instant, OffsetDateTime, ZoneOffset}
import java.util.UUID

import fulax.FulaxError
import fulax.schema.{Column, ColumnType, SchemaDef, TableDef}
import play.api.libs.json._

/**
 * The document API handed to Fulax functions — the equivalent of Convex's
 * `ctx.db`. Functions see whole JSON documents; this layer splits them into
 * hot columns + JSONB `doc` on write and merges them back on read.
 *
 * Field-name convention: JSON is camelCase (matching the source repos),
 * SQL is snake_case. The translation is mechanical (`categoryId` ⇄
 * `category_id`) and happens only here, at the boundary.
 *
 * Read/write tracking: every touched table is reported to the supplied
 * recorder — that is what powers reactive invalidation (the engine re-runs
 * exactly the subscriptions whose read set intersects a mutation's write set).
 */
final class Tx(
    conn: Connection,
    schema: SchemaDef,
    onRead: String => Unit = _ => (),
    onWrite: String => Unit = _ => ()
) {
  import Tx._

  // ---- CRUD -------------------------------------------------------------

  def insert(table: String, fields: JsObject): JsObject = {
    val t = tableDef(table)
    onWrite(table)
    val (hot, doc) = split(t, fields)
    val cols       = hot.map(_._1.name) :+ "doc"
    val params     = hot.map { case (c, v) => HotParam(c, v) } :+ DocParam(doc)
    val sql =
      s"INSERT INTO ${t.name} (${cols.mkString(", ")}) VALUES (${cols.map(_ => "?").mkString(", ")}) RETURNING *"
    queryRows(t, sql, params).headOption
      .getOrElse(throw FulaxError.Validation(s"Insert into $table returned no row"))
  }

  def get(table: String, id: String): Option[JsObject] = {
    val t = tableDef(table)
    onRead(table)
    queryRows(t, s"SELECT * FROM ${t.name} WHERE id = ?", Seq(IdParam(parseId(table, id)))).headOption
  }

  /** Merge-patch: provided hot columns are updated, doc keys are merged (Convex `patch`). */
  def patch(table: String, id: String, fields: JsObject): JsObject = {
    val t = tableDef(table)
    onWrite(table)
    val (hot, doc) = split(t, fields)
    val sets =
      hot.map { case (c, _) => s"${c.name} = ?" } ++
        (if (doc.fields.nonEmpty) Seq("doc = doc || ?::jsonb") else Nil) :+
        "updated_at = now()"
    val params =
      hot.map { case (c, v) => HotParam(c, v) } ++
        (if (doc.fields.nonEmpty) Seq(DocParam(doc)) else Nil) :+
        IdParam(parseId(table, id))
    val sql = s"UPDATE ${t.name} SET ${sets.mkString(", ")} WHERE id = ? RETURNING *"
    queryRows(t, sql, params).headOption
      .getOrElse(throw FulaxError.DocumentNotFound(table, id))
  }

  /** Full replace: every hot column is set (absent ⇒ NULL), doc is swapped wholesale. */
  def replace(table: String, id: String, fields: JsObject): JsObject = {
    val t = tableDef(table)
    onWrite(table)
    val (hot, doc) = split(t, fields)
    val hotByName  = hot.map { case (c, v) => c.name -> v }.toMap
    val allHot     = t.columns.map(c => c -> hotByName.getOrElse(c.name, JsNull))
    val sets   = allHot.map { case (c, _) => s"${c.name} = ?" } :+ "doc = ?::jsonb" :+ "updated_at = now()"
    val params = allHot.map { case (c, v) => HotParam(c, v) } :+ DocParam(doc) :+ IdParam(parseId(table, id))
    val sql    = s"UPDATE ${t.name} SET ${sets.mkString(", ")} WHERE id = ? RETURNING *"
    queryRows(t, sql, params).headOption
      .getOrElse(throw FulaxError.DocumentNotFound(table, id))
  }

  def delete(table: String, id: String): Boolean = {
    val t = tableDef(table)
    onWrite(table)
    withStatement(s"DELETE FROM ${t.name} WHERE id = ?", Seq(IdParam(parseId(table, id)))) {
      _.executeUpdate() > 0
    }
  }

  // ---- Querying ---------------------------------------------------------

  def query(table: String): QueryBuilder = {
    val t = tableDef(table)
    new QueryBuilder(this, t)
  }

  private[db] def runQuery(t: TableDef, sql: String, params: Seq[Param]): Vector[JsObject] = {
    onRead(t.name)
    queryRows(t, sql, params)
  }

  // ---- Internals ----------------------------------------------------------

  private def tableDef(table: String): TableDef =
    schema.table(table).getOrElse(throw FulaxError.TableNotFound(table))

  private def parseId(table: String, id: String): UUID =
    try UUID.fromString(id)
    catch { case _: IllegalArgumentException => throw FulaxError.DocumentNotFound(table, id) }

  /** Splits a JSON document into (hot column values, residual doc). */
  private def split(t: TableDef, fields: JsObject): (Vector[(Column, JsValue)], JsObject) = {
    val (hot, rest) = fields.fields.toVector.partitionMap { case (key, value) =>
      t.column(camelToSnake(key)) match {
        case Some(col) => Left(col -> value)
        case None      => Right(key -> value)
      }
    }
    (hot, JsObject(rest))
  }

  private def queryRows(t: TableDef, sql: String, params: Seq[Param]): Vector[JsObject] =
    withStatement(sql, params) { st =>
      val rs   = st.executeQuery()
      val rows = Vector.newBuilder[JsObject]
      while (rs.next()) rows += rowToJson(t, rs)
      rows.result()
    }

  private def withStatement[A](sql: String, params: Seq[Param])(f: PreparedStatement => A): A = {
    val st = conn.prepareStatement(sql)
    try {
      params.zipWithIndex.foreach { case (p, i) => bind(st, i + 1, p) }
      try f(st)
      catch {
        case e: java.sql.SQLException if e.getSQLState == "23505" =>
          throw FulaxError.UniqueViolation(sql.takeWhile(_ != '('), Option(e.getMessage).getOrElse(""))
        case e: java.sql.SQLException if e.getSQLState == "23502" =>
          throw FulaxError.Validation(
            s"A required (NOT NULL) hot column is missing: ${Option(e.getMessage).getOrElse("")}"
          )
      }
    } finally st.close()
  }

  private def bind(st: PreparedStatement, i: Int, p: Param): Unit = p match {
    case IdParam(id)   => st.setObject(i, id)
    case DocParam(doc) =>
      val o = new org.postgresql.util.PGobject()
      o.setType("jsonb")
      o.setValue(Json.stringify(doc))
      st.setObject(i, o)
    case HotParam(col, v) => bindHot(st, i, col, v)
  }

  private def bindHot(st: PreparedStatement, i: Int, col: Column, v: JsValue): Unit = {
    def fail() = throw FulaxError.Validation(
      s"Field '${snakeToCamel(col.name)}' expects ${col.tpe}, got: ${Json.stringify(v)}"
    )
    v match {
      case JsNull => st.setNull(i, java.sql.Types.NULL)
      case _ =>
        col.tpe match {
          case ColumnType.Text => v match {
            case JsString(s) => st.setString(i, s); case _ => fail()
          }
          case ColumnType.Int8 => v match {
            case JsNumber(n) if n.isValidLong => st.setLong(i, n.toLong); case _ => fail()
          }
          case ColumnType.Float8 => v match {
            case JsNumber(n) => st.setDouble(i, n.toDouble); case _ => fail()
          }
          case ColumnType.Numeric => v match {
            case JsNumber(n) => st.setBigDecimal(i, n.bigDecimal); case _ => fail()
          }
          case ColumnType.Bool => v match {
            case JsBoolean(b) => st.setBoolean(i, b); case _ => fail()
          }
          case ColumnType.Timestamptz => v match {
            // Timestamps travel as epoch millis, like Convex's _creationTime.
            case JsNumber(n) if n.isValidLong =>
              st.setObject(i, OffsetDateTime.ofInstant(Instant.ofEpochMilli(n.toLong), ZoneOffset.UTC))
            case _ => fail()
          }
          case ColumnType.Uuid => v match {
            case JsString(s) =>
              try st.setObject(i, UUID.fromString(s))
              catch { case _: IllegalArgumentException => fail() }
            case _ => fail()
          }
        }
    }
  }

  private def rowToJson(t: TableDef, rs: ResultSet): JsObject = {
    val system = Seq(
      "id"        -> JsString(rs.getObject("id", classOf[UUID]).toString),
      "createdAt" -> JsNumber(rs.getObject("created_at", classOf[OffsetDateTime]).toInstant.toEpochMilli),
      "updatedAt" -> JsNumber(rs.getObject("updated_at", classOf[OffsetDateTime]).toInstant.toEpochMilli)
    )
    val hot = t.columns.map { c => snakeToCamel(c.name) -> readHot(rs, c) }
    val doc = Json.parse(rs.getString("doc")).as[JsObject]
    // Merge order makes hot columns authoritative over stale doc keys.
    doc ++ JsObject(system ++ hot)
  }

  private def readHot(rs: ResultSet, c: Column): JsValue = {
    val v: JsValue = c.tpe match {
      case ColumnType.Text        => Option(rs.getString(c.name)).map(JsString.apply).getOrElse(JsNull)
      case ColumnType.Int8        => val n = rs.getLong(c.name); if (rs.wasNull()) JsNull else JsNumber(n)
      case ColumnType.Float8      => val n = rs.getDouble(c.name); if (rs.wasNull()) JsNull else JsNumber(n)
      case ColumnType.Numeric     => Option(rs.getBigDecimal(c.name)).map(b => JsNumber(BigDecimal(b))).getOrElse(JsNull)
      case ColumnType.Bool        => val b = rs.getBoolean(c.name); if (rs.wasNull()) JsNull else JsBoolean(b)
      case ColumnType.Timestamptz =>
        Option(rs.getObject(c.name, classOf[OffsetDateTime]))
          .map(t => JsNumber(t.toInstant.toEpochMilli)).getOrElse(JsNull)
      case ColumnType.Uuid =>
        Option(rs.getObject(c.name, classOf[UUID])).map(u => JsString(u.toString)).getOrElse(JsNull)
    }
    v
  }
}

object Tx {
  sealed trait Param
  final case class IdParam(id: UUID)                  extends Param
  final case class DocParam(doc: JsObject)            extends Param
  final case class HotParam(col: Column, v: JsValue)  extends Param

  private[db] def camelToSnake(s: String): String =
    s.replaceAll("([a-z0-9])([A-Z])", "$1_$2").toLowerCase
  private[db] def snakeToCamel(s: String): String = {
    val parts = s.split("_")
    (parts.head +: parts.tail.map(_.capitalize)).mkString
  }
}

/** Filter operators available on hot + system columns. */
enum Op(val sql: String) {
  case Eq  extends Op("=")
  case Neq extends Op("<>")
  case Lt  extends Op("<")
  case Lte extends Op("<=")
  case Gt  extends Op(">")
  case Gte extends Op(">=")
}

/**
 * SQL query builder over hot columns. Narrow on purpose: anything fancier
 * (joins, doc-path filters, aggregates) gets hand-written SQL in a module,
 * not a leakier abstraction here.
 */
final class QueryBuilder private[db] (
    tx: Tx,
    t: TableDef,
    filters: Vector[(Column, Op, JsValue)] = Vector.empty,
    order: Option[(Column, Boolean)] = None,
    max: Option[Int] = None
) {
  import Tx._

  def where(field: String, op: Op, value: JsValue): QueryBuilder =
    new QueryBuilder(tx, t, filters :+ ((resolve(field), op, value)), order, max)

  def whereEq(field: String, value: JsValue): QueryBuilder = where(field, Op.Eq, value)

  def orderBy(field: String, ascending: Boolean = true): QueryBuilder =
    new QueryBuilder(tx, t, filters, Some((resolve(field), ascending)), max)

  def limit(n: Int): QueryBuilder = new QueryBuilder(tx, t, filters, order, Some(n))

  def collect(): Vector[JsObject] = {
    val whereSql = filters.zipWithIndex.map {
      case ((c, _, JsNull), _) => s"${c.name} IS NULL"
      case ((c, op, _), _)     => s"${c.name} ${op.sql} ?"
    }
    val sql = Seq(
      Some(s"SELECT * FROM ${t.name}"),
      Option.when(whereSql.nonEmpty)(s"WHERE ${whereSql.mkString(" AND ")}"),
      order.map { case (c, asc) => s"ORDER BY ${c.name} ${if (asc) "ASC" else "DESC"}" },
      max.map(n => s"LIMIT $n")
    ).flatten.mkString(" ")
    val params = filters.collect { case (c, _, v) if v != JsNull => HotParam(c, v) }
    tx.runQuery(t, sql, params)
  }

  def first(): Option[JsObject] = limit(1).collect().headOption

  private def resolve(field: String): Column = {
    val snake = camelToSnake(field)
    snake match {
      case "id"         => Column("id", ColumnType.Uuid)
      case "created_at" => Column("created_at", ColumnType.Timestamptz)
      case "updated_at" => Column("updated_at", ColumnType.Timestamptz)
      case _ => t.column(snake).getOrElse(throw FulaxError.ColumnNotFound(t.name, field))
    }
  }
}
