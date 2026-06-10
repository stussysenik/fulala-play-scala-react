package fulax

import scala.collection.mutable
import scala.concurrent.{ExecutionContext, Future}

import fulax.auth.Identity
import fulax.db.{Database, SchemaSync, Tx}
import fulax.functions._
import fulax.reactive.InvalidationBus
import fulax.schema.SchemaDef
import play.api.libs.json.{JsObject, JsValue}

/** A query's value plus the tables it read — the engine's subscription unit. */
final case class QueryResult(value: JsValue, readTables: Set[String])

/**
 * The Fulax runtime: owns the schema, the function registry, and the
 * execution semantics of the three function kinds. This is the single
 * entry point both transports (WebSocket subscriptions and one-shot HTTP)
 * call into — transports stay dumb.
 */
final class FulaxRuntime(
    val db: Database,
    domainModules: Seq[FulaxModule],
    val bus: InvalidationBus
)(using ec: ExecutionContext) {

  // Core capabilities ship as ordinary modules — auth is always present.
  private val modules: Seq[FulaxModule] = fulax.auth.AuthModule +: domainModules

  val schema: SchemaDef = SchemaDef(modules.flatMap(_.tables).toVector)
  val registry: FunctionRegistry = FunctionRegistry(modules.flatMap(_.functions))
  val crons: Seq[fulax.scheduler.CronJob] = modules.flatMap(_.crons)

  /** Idempotent — safe (and intended) to run at every boot. */
  def initialize(): Unit = SchemaSync.ensure(db, schema)

  /**
   * Runs a query in a read-only transaction, recording its table read set.
   * The read set is how subscriptions know when to re-run: it is data
   * observed at execution time, not a static declaration, so even
   * conditional reads are tracked correctly.
   */
  def runQuery(ref: String, args: JsObject, identity: Option[Identity] = None): QueryResult = {
    val fn    = registry.queryFn(ref)
    val reads = mutable.Set.empty[String]
    val value = db.withReadOnly { conn =>
      val tx = new Tx(conn, schema, onRead = reads += _)
      fn.handler(new QueryCtx(tx, identity), args)
    }
    QueryResult(value, reads.toSet)
  }

  /**
   * Runs a mutation transactionally. Invalidations are published strictly
   * AFTER commit: a subscriber re-running a query must see the new data,
   * and a rolled-back mutation must be invisible to everyone.
   */
  def runMutation(ref: String, args: JsObject, identity: Option[Identity] = None): JsValue = {
    val fn     = registry.mutationFn(ref)
    val writes = mutable.Set.empty[String]
    val value = db.withTransaction { conn =>
      val tx = new Tx(conn, schema, onWrite = writes += _)
      fn.handler(new MutationCtx(tx, identity), args)
    }
    bus.publish(writes.toSet)
    value
  }

  /** Runs an action: async, composes queries/mutations, never touches the db directly. */
  def runAction(ref: String, args: JsObject, identity: Option[Identity] = None): Future[JsValue] = {
    val fn     = registry.actionFn(ref)
    val caller = identity
    val ctx = new ActionCtx {
      val identity: Option[Identity]                        = caller
      def runQuery(ref: String, args: JsObject): JsValue    = FulaxRuntime.this.runQuery(ref, args, caller).value
      def runMutation(ref: String, args: JsObject): JsValue = FulaxRuntime.this.runMutation(ref, args, caller)
    }
    Future(fn.handler(ctx, args)).flatten
  }

  /** One-shot dispatch for the HTTP endpoint — any kind, uniform Future.
    * Total: every failure (including unknown refs) arrives as a failed
    * Future, never as a synchronous throw — callers recover in one place.
    */
  def call(ref: String, args: JsObject, identity: Option[Identity] = None): Future[JsValue] =
    Future(registry.lookup(ref)).flatMap {
      case _: QueryFn    => Future(runQuery(ref, args, identity).value)
      case _: MutationFn => Future(runMutation(ref, args, identity))
      case _: ActionFn   => runAction(ref, args, identity)
    }
}
