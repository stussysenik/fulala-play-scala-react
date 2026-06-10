package wiring

import javax.inject.{Inject, Provider, Singleton}
import scala.concurrent.{ExecutionContext, Future}

import com.google.inject.AbstractModule
import org.apache.pekko.actor.ActorSystem
import org.apache.pekko.actor.typed.scaladsl.adapter._
import play.api.inject.ApplicationLifecycle
import play.api.{Configuration, Logging}

import fulax.FulaxRuntime
import fulax.db.Database
import fulax.reactive.{PekkoInvalidationBus, SubscriptionEngine}
import fulax.scheduler.CronScheduler
import fulax.storage.{FileStore, LocalFileStore}

/**
 * Glue between Play's DI and the Fulax core. Everything Fulax is built HERE
 * and nowhere else — controllers receive finished singletons.
 */
class FulaxWiring extends AbstractModule {
  override def configure(): Unit = {
    bind(classOf[Database]).toProvider(classOf[DatabaseProvider]).asEagerSingleton()
    bind(classOf[FulaxRuntime]).toProvider(classOf[RuntimeProvider]).asEagerSingleton()
    bind(classOf[SubscriptionEngine]).toProvider(classOf[EngineProvider]).asEagerSingleton()
    bind(classOf[FileStore]).toProvider(classOf[FileStoreProvider]).asEagerSingleton()
    bind(classOf[CronScheduler]).toProvider(classOf[SchedulerProvider]).asEagerSingleton()
  }
}

@Singleton
class DatabaseProvider @Inject() (config: Configuration, lifecycle: ApplicationLifecycle)
    extends Provider[Database] {
  private lazy val db = {
    val database = Database.fromUrl(config.get[String]("fulala.db.url"))
    lifecycle.addStopHook(() => Future.successful(database.close()))
    database
  }
  def get(): Database = db
}

@Singleton
class RuntimeProvider @Inject() (db: Database, system: ActorSystem)(using ec: ExecutionContext)
    extends Provider[FulaxRuntime]
    with Logging {
  private lazy val runtime = {
    val r = new FulaxRuntime(db, fulala.modules.Registry.all, new PekkoInvalidationBus(system.toTyped))
    // Schema sync needs a live Postgres. In dev without one the app still
    // boots (static pages, /healthz); data calls will fail until it's up.
    try r.initialize()
    catch {
      case scala.util.control.NonFatal(e) =>
        logger.warn(s"Fulax schema sync skipped — database unreachable (${e.getMessage})")
    }
    r
  }
  def get(): FulaxRuntime = runtime
}

@Singleton
class EngineProvider @Inject() (runtime: FulaxRuntime)(using ec: ExecutionContext)
    extends Provider[SubscriptionEngine] {
  private lazy val engine = new SubscriptionEngine(runtime)
  def get(): SubscriptionEngine = engine
}

@Singleton
class FileStoreProvider @Inject() (config: Configuration) extends Provider[FileStore] {
  private lazy val store =
    new LocalFileStore(java.nio.file.Paths.get(config.get[String]("fulala.files.dir")))
  def get(): FileStore = store
}

@Singleton
class SchedulerProvider @Inject() (
    runtime: FulaxRuntime,
    system: ActorSystem,
    lifecycle: ApplicationLifecycle
)(using ec: ExecutionContext)
    extends Provider[CronScheduler] {
  private lazy val scheduler = {
    val s = new CronScheduler(runtime, system.toTyped)
    s.start(runtime.crons)
    lifecycle.addStopHook(() => Future.successful(s.stop()))
    s
  }
  def get(): CronScheduler = scheduler
}
