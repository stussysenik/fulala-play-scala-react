package fulax.functions

import scala.concurrent.Future

import fulax.FulaxError
import fulax.auth.Identity
import fulax.db.Tx
import fulax.schema.TableDef
import play.api.libs.json.{JsObject, JsValue}

/**
 * The Fulax function model — the Scala mirror of Convex's
 * `query` / `mutation` / `action` trichotomy:
 *
 *   query     read-only, automatically reactive: the engine records which
 *             tables it reads and re-runs it when any of them change.
 *   mutation  transactional read-write; its table writes become invalidation
 *             events on commit (and nothing leaks on rollback).
 *   action    async, side-effectful (HTTP calls, payment providers); no
 *             direct db access — it composes queries and mutations instead,
 *             so every db touch keeps its transactional + reactive guarantees.
 */

final case class FunctionRef(module: String, name: String) {
  override def toString: String = s"$module:$name"
}

object FunctionRef {
  def parse(s: String): FunctionRef = s.split(":", 2) match {
    case Array(m, f) if m.nonEmpty && f.nonEmpty => FunctionRef(m, f)
    case _ => throw FulaxError.FunctionNotFound(s)
  }
}

final class QueryCtx(val db: Tx, val identity: Option[Identity])

final class MutationCtx(val db: Tx, val identity: Option[Identity])

/** Actions reach the database only through other functions — by design. */
trait ActionCtx {
  def identity: Option[Identity]
  def runQuery(ref: String, args: JsObject): JsValue
  def runMutation(ref: String, args: JsObject): JsValue
}

sealed trait FulaxFunction { def ref: FunctionRef }

final case class QueryFn(ref: FunctionRef, handler: (QueryCtx, JsObject) => JsValue)
    extends FulaxFunction
final case class MutationFn(ref: FunctionRef, handler: (MutationCtx, JsObject) => JsValue)
    extends FulaxFunction
final case class ActionFn(ref: FunctionRef, handler: (ActionCtx, JsObject) => Future[JsValue])
    extends FulaxFunction

/**
 * A domain module is the unit of composition: its tables join the global
 * schema, its functions join the global registry. Modules never import each
 * other — shared needs live in core.
 */
trait FulaxModule {
  def name: String
  def tables: Seq[TableDef]
  def functions: Seq[FulaxFunction]
  /** Recurring jobs this module needs (daily snapshots, FX refresh, …). */
  def crons: Seq[fulax.scheduler.CronJob] = Seq.empty

  // Sugar so module code reads `query("listByCategory") { (ctx, args) => … }`.
  protected def query(fn: String)(handler: (QueryCtx, JsObject) => JsValue): QueryFn =
    QueryFn(FunctionRef(name, fn), handler)
  protected def mutation(fn: String)(handler: (MutationCtx, JsObject) => JsValue): MutationFn =
    MutationFn(FunctionRef(name, fn), handler)
  protected def action(fn: String)(handler: (ActionCtx, JsObject) => Future[JsValue]): ActionFn =
    ActionFn(FunctionRef(name, fn), handler)
}

final class FunctionRegistry private (byRef: Map[String, FulaxFunction]) {

  def lookup(ref: String): FulaxFunction =
    byRef.getOrElse(ref, throw FulaxError.FunctionNotFound(ref))

  def queryFn(ref: String): QueryFn = lookup(ref) match {
    case q: QueryFn  => q
    case other       => throw FulaxError.WrongFunctionKind(ref, "query", kindOf(other))
  }

  def mutationFn(ref: String): MutationFn = lookup(ref) match {
    case m: MutationFn => m
    case other         => throw FulaxError.WrongFunctionKind(ref, "mutation", kindOf(other))
  }

  def actionFn(ref: String): ActionFn = lookup(ref) match {
    case a: ActionFn => a
    case other       => throw FulaxError.WrongFunctionKind(ref, "action", kindOf(other))
  }

  def kindOf(f: FulaxFunction): String = f match {
    case _: QueryFn    => "query"
    case _: MutationFn => "mutation"
    case _: ActionFn   => "action"
  }

  def all: Iterable[FulaxFunction] = byRef.values
}

object FunctionRegistry {
  def apply(functions: Seq[FulaxFunction]): FunctionRegistry = {
    val duplicates = functions.groupBy(_.ref.toString).collect { case (ref, fs) if fs.size > 1 => ref }
    require(duplicates.isEmpty, s"Duplicate Fulax functions: ${duplicates.mkString(", ")}")
    new FunctionRegistry(functions.map(f => f.ref.toString -> f).toMap)
  }
}
